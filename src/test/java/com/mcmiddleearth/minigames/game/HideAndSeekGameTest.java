package com.mcmiddleearth.minigames.game;

import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.testutil.LegacyReaders;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import com.mcmiddleearth.minigames.testutil.RecordingPlayer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Hide and Seek on the shared layer (Task 16). The characterisation tests pin 2.6.3's Hide and Seek as the survey
 * records it (games.md §2.3, §3.1, §4.6); the fix tests pin fixes 1.14, 1.16 and 2.1. A game runs for real here: the
 * hiding and seeking phases run on the scheduler, and moves are fired as events.
 */
class HideAndSeekGameTest extends MiniGamesTest {

    private World world;
    private int nextId = 1;

    @BeforeEach
    void world() {
        // the first player creates the world "world"
        server.addPlayer("Anchor").disconnect();
        world = server.getWorld("world");
    }

    // ---------------------------------------------------------------- helpers

    private Location at(double x, double z) {
        return new Location(world, x, 64, z, 0f, 0f);
    }

    private RecordingPlayer member(String name, double x, double z) {
        return member(name, new UUID(0, nextId++), x, z);
    }

    private RecordingPlayer member(String name, UUID uuid, double x, double z) {
        RecordingPlayer p = new RecordingPlayer(server, name, uuid);
        server.addPlayer(p);
        p.setLocation(at(x, z));
        p.setOp(true);
        return p;
    }

    private HideAndSeekGame game(String name) {
        return (HideAndSeekGame) plugin.games().byName(name).orElseThrow();
    }

    /** The manager creates a game at their own place, and the others join it. */
    private HideAndSeekGame gameWith(String name, RecordingPlayer manager, RecordingPlayer... others) {
        run(manager, "game create hide " + name);
        for (RecordingPlayer other : others) {
            run(other, "game join " + name);
        }
        return game(name);
    }

    private void ticks(int n) {
        server.getScheduler().performTicks(n);
    }

    private void moveTo(RecordingPlayer p, Location to) {
        Location from = p.getLocation();
        p.setLocation(to);
        server.getPluginManager().callEvent(new PlayerMoveEvent(p, from, to));
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    private static List<String> sorted(List<String> parts) {
        List<String> copy = new ArrayList<>(parts);
        copy.sort(String::compareTo);
        return copy;
    }

    private YamlConfiguration highscores() {
        return LegacyReaders.yaml(new File(PluginData.getHighscoreDir(), "highscore.yml"));
    }

    private int wins(String path, UUID uuid) {
        return LegacyReaders.wins(highscores(), path, uuid);
    }

    private static PotionEffect effect(Player p, PotionEffectType type) {
        return p.getPotionEffect(type);
    }

    /** A manager M and three players, B the seeker: the hiding phase has started and the seeking one has not. */
    private HideAndSeekGame hidingRound(RecordingPlayer m, RecordingPlayer a, RecordingPlayer b,
                                        RecordingPlayer c) {
        HideAndSeekGame game = gameWith("g1", m, a, b, c);
        run(m, "game seeker B");
        run(m, "game hide 20 30 5");
        ticks(2);
        return game;
    }

    /** From the hiding phase on to the seeking phase (hide time 5 s). */
    private void startSeeking() {
        ticks(100);
    }

    // ------------------------------------------------- characterisation tests

    @Test
    void seekerChosenAndHidersFound() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        HideAndSeekGame game = gameWith("g1", m, a, b, c);
        assertTrue(game.joinAllowed(), "a game is announced when it is created, and open between rounds");
        plainMessages(m);
        plainMessages(b);

        run(m, "game seeker B");

        assertEquals(List.of("[MiniGames] B will be the next seeker."), plainMessages(m));
        assertEquals(List.of("[MiniGames] You are assigned to be the next seeker."), plainMessages(b));
        assertEquals("Next Seeker: B", plain(game.getBoard().getScoreboard().getObjective("PlayerCount")
                .displayName()));
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            p.takeTitleParts();
            plainMessages(p);
        }

        // hiding phase: the radius and the titles
        run(m, "game hide 20 30 5");
        ticks(2);

        assertTrue(game.isHiding());
        assertFalse(game.isSeeking());
        assertEquals(b.getUniqueId(), game.getSeeker().getUniqueId());
        PotionEffect speed = effect(b, PotionEffectType.SPEED);
        assertNotNull(speed, "the seeker is fast");
        assertEquals(3, speed.getAmplifier());
        assertEquals((5 + 30) * 20 - 2, speed.getDuration(), 2, "for the whole round");
        assertEquals(80f, b.getLocation().getPitch(), "the seeker is sent to the warp looking down");
        assertEquals(List.of("[MiniGames] The radius is 20"), plainMessages(a));
        assertEquals(sorted(List.of("times 20/80/20", "title §9 FREEZE!!!", "subtitle  Wait for other players to hide.")),
                sorted(b.takeTitleParts()));
        assertEquals(sorted(List.of("times 20/80/20", "title §e HIDE!!!", "subtitle  ")), sorted(a.takeTitleParts()));
        assertEquals("§eHide and Seek: Hiding", game.getBossBar().getTitle());
        assertEquals("§6<Seeker ", game.getGameChatTag(b));
        assertNotNull(game.getGameChatTag(a));
        assertFalse(game.getGameChatTag(a).startsWith("§6<Seeker"));

        // between the phases a late joiner is refused
        RecordingPlayer late = member("Late", 0, 0);
        plainMessages(late);
        run(late, "game join g1");
        assertFalse(game.isInGame(late.getUniqueId()));
        assertEquals(List.of("[MiniGames] You can't join this game at the moment, try later."), plainMessages(late));

        // the hiders are listed; the seeker is not
        plainMessages(m);
        run(m, "game hiddenlist");
        assertEquals(List.of("[MiniGames] These are the still hidden players:", "[MiniGames] [M, A, C]"),
                plainMessages(m));

        // the seeker may not look up while the others hide
        PlayerMoveEvent lookUp = new PlayerMoveEvent(b, b.getLocation(),
                new Location(world, 0, 64, 0, 0f, 10f));
        server.getPluginManager().callEvent(lookUp);
        assertTrue(lookUp.isCancelled());
        assertEquals(80f, b.getLocation().getPitch());

        // seeking phase
        startSeeking();
        assertTrue(game.isSeeking());
        assertFalse(game.isHiding());
        assertEquals("§eHide and Seek: Seeking", game.getBossBar().getTitle());
        assertTrue(a.isSilent() && c.isSilent() && m.isSilent(), "hiders are silent while they are sought");
        assertEquals(sorted(List.of("times 20/80/20", "title §e SEEK!!!", "subtitle  Try to find the other players.")),
                sorted(b.takeTitleParts()));
        assertEquals(sorted(List.of("times 20/80/20", "title §9 FREEZE!!!", "subtitle B is seeking you.")),
                sorted(a.takeTitleParts()));

        // finding hiders: within one block of the seeker
        a.setLocation(at(6, 0));
        c.setLocation(at(-6, 0));
        m.setLocation(at(0, 6));
        plainMessages(a);
        plainMessages(b);
        moveTo(b, at(5.5, 0));
        assertEquals(List.of("[MiniGames] B found you."), plainMessages(a));
        assertEquals(List.of("[MiniGames] You found A."), plainMessages(b));
        assertFalse(a.isSilent(), "a found player is no longer silent");
        run(m, "game hiddenlist");
        assertEquals("[MiniGames] [M, C]", plainMessages(m).getLast());

        moveTo(b, at(-5.5, 0));
        moveTo(b, at(0, 5.5));
        // the last hider found: the round stops
        assertFalse(game.isSeeking());
        assertNull(game.getSeeker());
        assertNull(effect(b, PotionEffectType.SPEED), "the seeker's speed is taken away");
        assertEquals(sorted(List.of("times 20/80/20", "title §6YOU WON", "subtitle You found all players.")),
                sorted(b.takeTitleParts()));
        assertTrue(a.takeTitleParts().contains("subtitle B found all players."));
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            assertEquals(0.0, p.getLocation().distance(at(0, 0)), 0.01, p.getName() + " is back at the warp");
        }
        assertEquals("Next Seeker: ?", plain(game.getBoard().getScoreboard().getObjective("PlayerCount")
                .displayName()));
        assertEquals("§eHide and Seek", game.getBossBar().getTitle());
        assertTrue(game.joinAllowed(), "open again between rounds");
    }

    @Test
    void highscoreHideAndSeekSections() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        HideAndSeekGame game = hidingRound(m, a, b, c);
        startSeeking();
        a.setLocation(at(6, 0));
        c.setLocation(at(-6, 0));
        m.setLocation(at(0, 6));
        moveTo(b, at(5.5, 0));          // A is found; C and M are not
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            p.takeTitleParts();
        }

        ticks(30 * 20);                 // the seeking time runs out

        assertFalse(game.isSeeking());
        assertEquals(sorted(List.of("times 20/80/20", "title §9GAME OVER", "subtitle You found not all players.")),
                sorted(b.takeTitleParts()));
        assertEquals(sorted(List.of("times 20/80/20", "title §6YOU WON", "subtitle B found you not.")),
                sorted(c.takeTitleParts()));
        assertEquals(sorted(List.of("times 20/80/20", "title §9GAME OVER",
                "subtitle B found you but not all players.")), sorted(a.takeTitleParts()));
        assertEquals(1, wins("hide.hide", c.getUniqueId()), "a player who stayed hidden wins as a hider");
        assertEquals(1, wins("hide.hide", m.getUniqueId()));
        assertEquals(0, wins("hide.hide", a.getUniqueId()));
        assertEquals(0, wins("hide.seek", b.getUniqueId()), "the seeker did not find everybody");

        // second round: the seeker finds everybody
        run(m, "game seeker B");
        run(m, "game hide 20 30 5");
        ticks(2);
        startSeeking();
        a.setLocation(at(6, 0));
        c.setLocation(at(-6, 0));
        m.setLocation(at(0, 6));
        moveTo(b, at(5.5, 0));
        moveTo(b, at(-5.5, 0));
        moveTo(b, at(0, 5.5));

        assertFalse(game.isSeeking());
        assertEquals(1, wins("hide.seek", b.getUniqueId()), "a seeker who found everybody wins");
        assertEquals(1, wins("hide.hide", c.getUniqueId()), "the hider wins of round one stay");
        YamlConfiguration file = highscores();
        assertTrue(file.isConfigurationSection("hide.seek") && file.isConfigurationSection("hide.hide"));
    }

    @Test
    void gameModeAndEffectsRestoredAfterEnd() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            p.setGameMode(GameMode.SURVIVAL);
            p.setAllowFlight(true);
        }
        a.setFlying(true);
        a.setGlowing(true);
        a.setSilent(true);
        a.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 5000, 0));
        // Hide and Seek hands out nothing and takes nothing: the hotbar and the armour stay as they are
        a.getInventory().setItem(0, new ItemStack(Material.DIAMOND, 3));
        a.getInventory().setItem(5, new ItemStack(Material.COMPASS));
        a.getInventory().setHelmet(new ItemStack(Material.GOLDEN_HELMET));
        HideAndSeekGame game = hidingRound(m, a, b, c);
        assertEquals(Material.DIAMOND, a.getInventory().getItem(0).getType());
        assertEquals(Material.GOLDEN_HELMET, a.getInventory().getHelmet().getType());

        // in the game
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            assertEquals(GameMode.ADVENTURE, p.getGameMode(), p.getName());
            assertFalse(p.getAllowFlight(), p.getName() + " can't fly in a Hide and Seek game");
            assertSame(game.getBoard().getScoreboard(), p.getScoreboard());
        }
        startSeeking();
        assertTrue(game.isSeeking());

        run(m, "game end");

        Scoreboard main = server.getScoreboardManager().getMainScoreboard();
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            assertEquals(GameMode.SURVIVAL, p.getGameMode(), p.getName());
            assertTrue(p.getAllowFlight(), p.getName());
            assertSame(main, p.getScoreboard(), p.getName());
            assertNull(effect(p, PotionEffectType.SPEED), p.getName() + " keeps no speed");
        }
        assertEquals(3, a.getInventory().getItem(0).getAmount());
        assertEquals(Material.DIAMOND, a.getInventory().getItem(0).getType());
        assertEquals(Material.COMPASS, a.getInventory().getItem(5).getType());
        assertEquals(Material.GOLDEN_HELMET, a.getInventory().getHelmet().getType());
        assertTrue(a.isFlying());
        assertTrue(a.isGlowing());
        assertTrue(a.isSilent(), "the silence A came with comes back");
        assertFalse(c.isSilent());
        assertNotNull(effect(a, PotionEffectType.NIGHT_VISION), "an effect the player came with stays");
        assertTrue(game.hasEnded());
        assertFalse(plugin.games().byName("g1").isPresent());
    }

    @Test
    void seekerQuitStopsTheRound() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        HideAndSeekGame game = hidingRound(m, a, b, c);
        startSeeking();
        for (RecordingPlayer p : List.of(m, a, c)) {
            plainMessages(p);
            p.takeTitleParts();
        }

        b.disconnect();

        assertFalse(game.isSeeking());
        assertNull(game.getSeeker());
        assertTrue(plainMessages(a).contains("[MiniGames] The seeker left."));
        assertTrue(plainMessages(m).contains("[MiniGames] The seeker left."));
        assertTrue(c.takeTitleParts().contains("title §6YOU WON"), "the hiders who were never found win");
        assertEquals(1, wins("hide.hide", a.getUniqueId()));
        assertEquals(0, wins("hide.seek", b.getUniqueId()));
        assertTrue(game.joinAllowed());
    }

    @Test
    void sidebarsAndBarShowTheRound() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        HideAndSeekGame game = gameWith("g1", m, a, b);
        Scoreboard board = game.getBoard().getScoreboard();
        assertEquals("PlayerCount", board.getObjective(DisplaySlot.SIDEBAR).getName());
        assertEquals("Next Seeker: ?", plain(board.getObjective("PlayerCount").displayName()));
        assertEquals(3, board.getObjective("PlayerCount").getScore("§9players ").getScore());
        assertEquals(1.0, game.getBossBar().getProgress());
        assertEquals("§eHide and Seek", game.getBossBar().getTitle());
        assertTrue(game.getBossBar().getPlayers().containsAll(List.of(m, a, b)));

        run(m, "game seeker A");
        run(m, "game hide 20 30 5");
        ticks(2);

        Objective hiding = board.getObjective(DisplaySlot.SIDEBAR);
        assertEquals("HidingTime", hiding.getName());
        assertEquals("Seeker: A", plain(hiding.displayName()));
        assertEquals(5, hiding.getScore("§ehiding time remaining: ").getScore());
        ticks(40);
        assertEquals(3, hiding.getScore("§ehiding time remaining: ").getScore(), "one second per 20 ticks");

        ticks(60);
        Objective seeking = board.getObjective(DisplaySlot.SIDEBAR);
        assertEquals("SeekingTime", seeking.getName());
        assertEquals("Seeker: A", plain(seeking.displayName()));
        assertEquals(30, seeking.getScore("§eseeking time remaining: ").getScore(), 2);
        assertEquals(2, seeking.getScore("§chidden Players: ").getScore());
        assertEquals(0, seeking.getScore("§alocated Players: ").getScore());
        assertTrue(game.getBossBar().getPlayers().containsAll(List.of(m, a, b)));

        run(m, "game leave");
        assertFalse(game.getBossBar().getPlayers().contains(m), "a player who leaves loses the bar");
    }

    @Test
    void areaLimitsFollowThePhase() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        HideAndSeekGame game = gameWith("g1", m, a, b);
        assertEquals(10, game.allowedRadius(a), "between rounds the radius is 10");
        run(m, "game seeker B");
        run(m, "game hide 25 30 5");
        ticks(2);
        assertEquals(5, game.allowedRadius(b), "the seeker is caged while the others hide");
        assertEquals(25, game.allowedRadius(a));
        startSeeking();
        assertEquals(25, game.allowedRadius(b));
        assertEquals(25, game.allowedRadius(a));
        run(m, "game radius 40");
        assertEquals(40, game.allowedRadius(a), "/game radius changes the round");
        assertTrue(plainMessages(a).contains("[MiniGames] The radius is 40"));
    }

    @Test
    void radiusZeroMeansTen() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        HideAndSeekGame game = gameWith("g1", m, a, b);
        plainMessages(a);

        run(m, "game seeker B");
        run(m, "game hide 0 30 5");
        ticks(2);

        assertEquals(10, game.allowedRadius(a));
        assertEquals(List.of("[MiniGames] The radius is 10"), plainMessages(a));
    }

    @Test
    void tphereAndMessages() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        gameWith("g1", m, a, b);
        member("Out", 50, 50);
        a.setLocation(at(7, 7));
        m.setLocation(at(2, 3));
        plainMessages(m);

        run(m, "game tphere A");
        assertEquals(0.0, a.getLocation().distance(at(2, 3)), 0.01);
        assertEquals(List.of("[MiniGames] You tp´d A to you."), plainMessages(m));

        run(m, "game tphere Out");
        assertEquals(List.of("[MiniGames] Player not found."), plainMessages(m));

        b.disconnect();
        run(m, "game tphere B");
        assertEquals(List.of("[MiniGames] You can´t teleport this player, he is not online."), plainMessages(m));
    }

    @Test
    void ghastTearAndUpCommandsAreBlockedForTheRound() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        RecordingPlayer outsider = member("Out", 50, 50);
        HideAndSeekGame game = hidingRound(m, a, b, c);
        assertTrue(game.isHiding());
        a.getInventory().setItemInMainHand(new ItemStack(Material.GHAST_TEAR));
        b.getInventory().setItemInMainHand(new ItemStack(Material.GHAST_TEAR));
        outsider.getInventory().setItemInMainHand(new ItemStack(Material.GHAST_TEAR));

        for (RecordingPlayer p : List.of(a, b)) {
            PlayerInteractEvent use = new PlayerInteractEvent(p, Action.RIGHT_CLICK_AIR,
                    p.getInventory().getItemInMainHand(), null, BlockFace.SELF);
            server.getPluginManager().callEvent(use);
            assertEquals(Event.Result.DENY, use.useItemInHand(), p.getName() + " can't use the item");
        }
        PlayerInteractEvent free = new PlayerInteractEvent(outsider, Action.RIGHT_CLICK_AIR,
                outsider.getInventory().getItemInMainHand(), null, BlockFace.SELF);
        server.getPluginManager().callEvent(free);
        assertNotEquals(Event.Result.DENY, free.useItemInHand());

        for (String command : List.of("/up", "//up 5")) {
            PlayerCommandPreprocessEvent blocked = new PlayerCommandPreprocessEvent(a, command);
            server.getPluginManager().callEvent(blocked);
            assertTrue(blocked.isCancelled(), command);
            PlayerCommandPreprocessEvent seekerBlocked = new PlayerCommandPreprocessEvent(b, command);
            server.getPluginManager().callEvent(seekerBlocked);
            assertTrue(seekerBlocked.isCancelled(), command);
            PlayerCommandPreprocessEvent allowed = new PlayerCommandPreprocessEvent(outsider, command);
            server.getPluginManager().callEvent(allowed);
            assertFalse(allowed.isCancelled(), command);
        }
        PlayerCommandPreprocessEvent other = new PlayerCommandPreprocessEvent(a, "/spawn");
        server.getPluginManager().callEvent(other);
        assertFalse(other.isCancelled());

        // the players of the game may still break blocks (the terrain rule only binds others)
        Block block = world.getBlockAt(2, 64, 2);
        BlockBreakEvent mine = new BlockBreakEvent(block, a);
        server.getPluginManager().callEvent(mine);
        assertFalse(mine.isCancelled());
    }

    @Test
    void endingTheGameStopsItsListenersAndTasks() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        HideAndSeekGame game = hidingRound(m, a, b, member("C", 0, 0));
        assertTrue(game.isHiding());

        run(m, "game end");
        ticks(1000);

        assertFalse(game.isSeeking(), "the seeking task never ran");
        for (RecordingPlayer p : List.of(m, a, b)) {
            assertTrue(p.takeTitleParts().stream().noneMatch(t -> t.contains("SEEK!!!")), p.getName());
        }
    }

    // ------------------------------------------------------------ fix tests

    /**
     * Fix 1.14: today's quit rule, a hider who quits counts as found and the last one's quit gives the seeker the win
     * (games.md §3.1), applies to the player who rejoined. 2.6.3 threw a NullPointerException instead: the base class
     * had already put the quitter on the main scoreboard, and the game looked for its team there.
     */
    @Test
    void hiderQuitCountsAsFoundAndLastHiderQuitGivesTheSeekerTheWin() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        HideAndSeekGame game = gameWith("g1", m, a, b);
        run(m, "game seeker M");
        run(m, "game hide 20 30 5");
        ticks(2);
        startSeeking();
        b.setLocation(at(3, 0));
        a.setLocation(at(-3, 0));
        run(m, "game hiddenlist");
        assertEquals("[MiniGames] [A, B]", plainMessages(m).getLast());
        Objective seeking = game.getBoard().getScoreboard().getObjective("SeekingTime");
        assertEquals(2, seeking.getScore("§chidden Players: ").getScore());
        assertEquals(0, seeking.getScore("§alocated Players: ").getScore());

        b.disconnect();
        RecordingPlayer back = new RecordingPlayer(server, "B", b.getUniqueId());
        server.addPlayer(back);
        back.setLocation(at(3, 0));

        assertSame(game.getBoard().getScoreboard(), back.getScoreboard(), "back on the game's board");
        assertTrue(game.isSeeking(), "one hider is left");
        assertEquals(1, seeking.getScore("§chidden Players: ").getScore());
        assertEquals(1, seeking.getScore("§alocated Players: ").getScore());
        run(m, "game hiddenlist");
        assertEquals("[MiniGames] [A]", plainMessages(m).getLast());
        assertTrue(game.isInGame(b.getUniqueId()), "a player who quits stays in the game");

        moveTo(back, at(40, 0));
        assertTrue(plainMessages(m).stream().noneMatch(t -> t.contains("found")), "B is not found twice");
        a.disconnect();

        assertFalse(game.isSeeking(), "the last hider quit: the seeker found everybody");
        assertEquals(1, wins("hide.seek", m.getUniqueId()));
    }

    /**
     * Fix 1.14. A seeker chosen while they are offline is kept as an OfflinePlayer, and 2.6.3 cast it to Player when
     * the round started, which threw. By UUID the player who came back is the seeker.
     */
    @Test
    void offlinePlayerChosenAsSeekerSeeksAfterRejoin() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        UUID bId = new UUID(0, 77);
        RecordingPlayer b = member("B", bId, 0, 0);
        HideAndSeekGame game = gameWith("g1", m, a, b);
        b.disconnect();
        run(m, "game seeker B");
        RecordingPlayer back = new RecordingPlayer(server, "B", bId);
        server.addPlayer(back);
        back.setLocation(at(0, 0));
        back.setOp(true);
        back.takeTitleParts();

        run(m, "game hide 20 30 5");
        ticks(2);

        assertTrue(game.isHiding());
        assertEquals(bId, game.getSeeker().getUniqueId());
        PotionEffect speed = effect(back, PotionEffectType.SPEED);
        assertNotNull(speed, "the player who came back is the seeker");
        assertEquals(3, speed.getAmplifier());
        assertEquals(sorted(List.of("times 20/80/20", "title §9 FREEZE!!!", "subtitle  Wait for other players to hide.")),
                sorted(back.takeTitleParts()));
        assertEquals(80f, back.getLocation().getPitch());
        run(m, "game hiddenlist");
        assertEquals("[MiniGames] [M, A]", plainMessages(m).getLast());
    }

    /**
     * Fix 1.14, found with it: the random seeker was an index into the online players taken from the size of all the
     * players, offline ones included, which threw for a game with absent players.
     */
    @Test
    void randomSeekerIsChosenAmongTheOnlinePlayers() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        List<RecordingPlayer> away = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            away.add(member("Away" + i, 0, 0));
        }
        List<RecordingPlayer> others = new ArrayList<>(away);
        others.add(0, a);
        HideAndSeekGame game = gameWith("g1", m, others.toArray(new RecordingPlayer[0]));
        for (RecordingPlayer p : away) {
            p.disconnect();
        }

        for (int round = 0; round < 30; round++) {
            game.hiding(10);
            UUID seeker = game.getSeeker().getUniqueId();
            assertTrue(seeker.equals(m.getUniqueId()) || seeker.equals(a.getUniqueId()), "round " + round);
            game.stop();
        }
    }

    /**
     * Fix 1.16. The seeker's own speed comes back when they leave the game. 2.6.3 took SPEED away after the
     * snapshot had put it back.
     */
    @Test
    void leavingSeekerKeepsTheirOwnSpeed() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        b.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 5000, 1));
        HideAndSeekGame game = hidingRound(m, a, b, c);
        assertEquals(3, effect(b, PotionEffectType.SPEED).getAmplifier(), "in the round the seeker is fast");

        run(b, "game leave");

        assertFalse(game.isInGame(b.getUniqueId()));
        PotionEffect speed = effect(b, PotionEffectType.SPEED);
        assertNotNull(speed, "the speed B came with is back");
        assertEquals(1, speed.getAmplifier());
        assertFalse(game.isHiding(), "the round stopped, as it did");
    }

    /** The same through /game end, which removes the players one by one. */
    @Test
    void endingTheGameKeepsTheSeekersOwnSpeed() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        b.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 5000, 1));
        hidingRound(m, a, b, c);
        startSeeking();

        run(m, "game end");

        PotionEffect speed = effect(b, PotionEffectType.SPEED);
        assertNotNull(speed);
        assertEquals(1, speed.getAmplifier());
        assertEquals(GameMode.SURVIVAL, b.getGameMode());
    }

    /**
     * Fix 1.14 and 2.1. Two Hide and Seek games at once keep their own radius, and the players of the second one are
     * held to it as the first one's are.
     */
    @Test
    void radiusLimitAppliesPerGame() {
        RecordingPlayer m1 = member("M1", 0, 0);
        RecordingPlayer p1 = member("P1", 0, 0);
        RecordingPlayer p2 = member("P2", 0, 0);
        RecordingPlayer m2 = member("M2", 500, 500);
        RecordingPlayer q1 = member("Q1", 500, 500);
        RecordingPlayer q2 = member("Q2", 500, 500);
        HideAndSeekGame g1 = gameWith("g1", m1, p1, p2);
        HideAndSeekGame g2 = gameWith("g2", m2, q1, q2);
        run(m1, "game seeker P1");
        run(m2, "game seeker Q1");
        run(m1, "game hide 10 600 1");
        run(m2, "game hide 30 600 1");
        ticks(30);
        assertTrue(g1.isSeeking() && g2.isSeeking());
        assertEquals(10, g1.allowedRadius(p2));
        assertEquals(30, g2.allowedRadius(q2));
        for (RecordingPlayer p : List.of(m1, p1, p2, m2, q1, q2)) {
            plainMessages(p);
        }

        moveTo(p2, at(20, 0));
        moveTo(q2, at(500 + 20, 500));
        moveTo(m2, at(500 + 40, 500));

        assertEquals(List.of("[MiniGames] You are not allowed to leave game area."), plainMessages(p2),
                "20 blocks out is beyond g1's radius 10");
        assertEquals(List.of(), plainMessages(q2), "20 blocks out is inside g2's radius 30");
        assertEquals(List.of("[MiniGames] You are not allowed to leave game area."), plainMessages(m2),
                "40 blocks out is beyond g2's radius 30");

        // /game radius of one game leaves the other one alone
        run(m1, "game radius 40");
        ticks(210);   // the "not allowed" message is sent once per 200 ticks
        for (RecordingPlayer p : List.of(m1, p1, p2, m2, q1, q2)) {
            plainMessages(p);
        }
        assertEquals(40, g1.allowedRadius(p2));
        assertEquals(30, g2.allowedRadius(q2));
        moveTo(p2, at(20, 0));
        moveTo(q2, at(500 + 35, 500));
        assertEquals(List.of(), plainMessages(p2), "20 blocks out is inside g1's new radius 40");
        assertEquals(List.of("[MiniGames] You are not allowed to leave game area."), plainMessages(q2),
                "g2 is still held to 30");
    }

    /** Ending one game leaves the other one's round running (fix 2.1 with the per game state). */
    @Test
    void endingOneGameLeavesTheOtherRoundRunning() {
        RecordingPlayer m1 = member("M1", 0, 0);
        RecordingPlayer p1 = member("P1", 0, 0);
        RecordingPlayer m2 = member("M2", 500, 500);
        RecordingPlayer q1 = member("Q1", 500, 500);
        HideAndSeekGame g1 = gameWith("g1", m1, p1);
        HideAndSeekGame g2 = gameWith("g2", m2, q1);
        run(m1, "game seeker P1");
        run(m2, "game seeker Q1");
        run(m1, "game hide 10 30 1");
        run(m2, "game hide 10 30 1");
        ticks(30);

        run(m1, "game end");
        ticks(20 * 30);

        assertTrue(g1.hasEnded());
        assertFalse(g2.hasEnded());
        assertFalse(g2.isSeeking(), "g2's own seeking time ran out");
        assertEquals(1, wins("hide.hide", m2.getUniqueId()), "g2's round went on and finished on its own");
    }

    // ------------------------------------------------- fix round 1 (R38)

    /** Records what the game does to the Dynmap map; Dynmap itself is absent in tests. */
    private static final class MapLog implements MapVisibility {
        final List<String> hidden = new ArrayList<>();
        final List<String> shown = new ArrayList<>();

        @Override
        public void hide(Player player) {
            hidden.add(player.getName());
        }

        @Override
        public void show(Player player) {
            shown.add(player.getName());
        }

        boolean visibleAgain(String name) {
            return shown.contains(name);
        }
    }

    private MapLog watchMap(HideAndSeekGame game) {
        MapLog log = new MapLog();
        game.setMapVisibility(log);
        return log;
    }

    @Test
    void leavingHiderIsShownOnDynmapAgain() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        HideAndSeekGame game = gameWith("g1", m, a, b, c);
        MapLog map = watchMap(game);
        run(m, "game seeker B");
        run(m, "game hide 20 30 5");
        ticks(2);
        assertEquals(List.of("M", "A", "C"), map.hidden);

        run(a, "game leave");
        assertTrue(map.visibleAgain("A"), "a hider who leaves is shown again");

        run(m, "game kick C");
        assertTrue(map.visibleAgain("C"), "a kicked hider is shown again");
    }

    @Test
    void endInAnyOrderShowsEveryHiderOnDynmap() {
        for (String seekerName : List.of("M", "C")) {   // the seeker is removed first, then last
            RecordingPlayer m = member(seekerName.equals("M") ? "M" : "M2", 0, 0);
            RecordingPlayer a = member("A" + seekerName, 0, 0);
            RecordingPlayer b = member("B" + seekerName, 0, 0);
            RecordingPlayer c = member("C" + seekerName, 0, 0);
            String game = "g" + seekerName;
            HideAndSeekGame g = gameWith(game, m, a, b, c);
            MapLog map = watchMap(g);
            RecordingPlayer seeker = seekerName.equals("M") ? m : c;
            run(m, "game seeker " + seeker.getName());
            run(m, "game hide 20 30 5");
            ticks(2);
            startSeeking();
            List<String> hiders = new ArrayList<>(map.hidden);
            assertEquals(3, hiders.size());

            run(m, "game end");

            for (String hider : hiders) {
                assertTrue(map.visibleAgain(hider), hider + " is on the map again (seeker " + seekerName + ")");
            }
        }
    }

    /**
     * R35 (g), checked: a hider who quits counts as found and is shown on Dynmap before they go, while still online.
     * So no player is hidden on the map while away, and a kick or the end while they are away owes them nothing.
     */
    @Test
    void aHiderWhoQuitsIsShownOnTheMapBeforeGoingOffline() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        HideAndSeekGame game = gameWith("g1", m, a, b, c);
        MapLog map = watchMap(game);
        run(m, "game seeker B");
        run(m, "game hide 20 30 5");
        ticks(2);

        a.disconnect();

        assertTrue(map.visibleAgain("A"));
        assertFalse(game.isHiddenPlayer(a.getUniqueId()));
        run(m, "game kick A");
        run(m, "game end");
        assertEquals(1, map.shown.stream().filter("A"::equals).count(), "shown once, when A quit");
    }

    @Test
    void nicknameSurvivesRoundEndAndGameEnd() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        a.displayName(Component.text("Aragorn"));
        a.playerListName(Component.text("Strider"));
        HideAndSeekGame game = hidingRound3(m, a, b);
        startSeeking();
        // R39: Hide and Seek never touches names, so a rename by another plugin during the round stays
        a.displayName(Component.text("Elessar"));
        a.playerListName(Component.text("[King] Elessar"));
        a.setLocation(at(6, 0));
        m.setLocation(at(0, 6));
        moveTo(b, at(5.5, 0));
        moveTo(b, at(0, 5.5));
        assertFalse(game.isSeeking(), "the round is over");

        assertEquals("Elessar", plain(a.displayName()), "the round end leaves the name alone");
        assertEquals("[King] Elessar", plain(a.playerListName()));
        assertEquals("M", plain(m.displayName()));

        run(m, "game end");

        assertEquals("Elessar", plain(a.displayName()), "so does the game end");
        assertEquals("[King] Elessar", plain(a.playerListName()));
    }

    private HideAndSeekGame hidingRound3(RecordingPlayer m, RecordingPlayer a, RecordingPlayer b) {
        HideAndSeekGame game = gameWith("g1", m, a, b);
        run(m, "game seeker B");
        run(m, "game hide 20 30 5");
        ticks(2);
        return game;
    }

    @Test
    void seekerCanWinAfterAHiderLeaves() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        HideAndSeekGame game = hidingRound3(m, a, b);
        startSeeking();
        run(a, "game leave");
        run(m, "game hiddenlist");
        assertEquals("[MiniGames] [M]", plainMessages(m).getLast(), "a hider who left is no longer hidden");
        m.setLocation(at(0, 6));

        moveTo(b, at(0, 5.5));

        assertFalse(game.isSeeking());
        assertEquals(1, wins("hide.seek", b.getUniqueId()), "the seeker found everybody who was left");
    }

    // ------------------------------------------------- fix round 2 (R43, R39)

    /**
     * R43: a {@code /game end} during a round decides the round before anybody is taken out, as 2.6.3's hidden list
     * did (it kept the hiders taken out). Taking the hiders out first emptied the hidden list (R38) and gave the
     * seeker, taken out last, a win for finding nobody. The hiders still hidden win, as at a timeout.
     */
    @Test
    void gameEndMidRoundWithSeekerLastGivesNoSeekWin() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        HideAndSeekGame game = gameWith("g1", m, a, b, c);
        run(m, "game seeker C");          // C joined last, so /game end takes them out last
        run(m, "game hide 20 30 5");
        ticks(2);
        startSeeking();
        a.setLocation(at(6, 0));
        moveTo(c, at(5.5, 0));            // A is found; M and B are not
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            p.takeTitleParts();
        }

        run(m, "game end");

        assertTrue(game.hasEnded());
        assertEquals(0, wins("hide.seek", c.getUniqueId()), "C found one of three");
        assertTrue(c.takeTitleParts().contains("subtitle You found not all players."));
        assertEquals(1, wins("hide.hide", m.getUniqueId()), "decided before anybody was taken out");
        assertEquals(1, wins("hide.hide", b.getUniqueId()));
        assertTrue(b.takeTitleParts().contains("subtitle C found you not."));
        assertEquals(0, wins("hide.hide", a.getUniqueId()));
    }

    /**
     * R43 (P62): when every hider left the game or was kicked, the seeker found nobody, so the round's end gives no
     * seek win. The round runs on to its time, as before.
     */
    @Test
    void allHidersLeavingGivesNoSeekWin() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        HideAndSeekGame game = gameWith("g1", m, a, b);
        run(m, "game seeker M");
        run(m, "game hide 20 30 5");
        ticks(2);
        startSeeking();

        run(a, "game leave");
        run(m, "game kick B");
        assertTrue(game.isSeeking(), "the round runs on to its time");
        m.takeTitleParts();
        ticks(30 * 20);

        assertFalse(game.isSeeking());
        assertEquals(0, wins("hide.seek", m.getUniqueId()), "M found nobody");
        assertEquals(sorted(List.of("times 20/80/20", "title §9GAME OVER", "subtitle You found not all players.")),
                sorted(m.takeTitleParts()));
        assertEquals(0, wins("hide.hide", a.getUniqueId()), "hiders who left don't win either");
        assertEquals(0, wins("hide.hide", b.getUniqueId()));
    }

    /** R43: the same when the seeker found some, and the hiders still hidden then left: not all were found. */
    @Test
    void lastHiderLeavingAfterAFindGivesNoSeekWin() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        HideAndSeekGame game = gameWith("g1", m, a, b);
        run(m, "game seeker M");
        run(m, "game hide 20 30 5");
        ticks(2);
        startSeeking();
        a.setLocation(at(6, 0));
        moveTo(m, at(5.5, 0));            // A is found
        run(b, "game leave");             // the last hider leaves
        a.takeTitleParts();
        ticks(30 * 20);

        assertFalse(game.isSeeking());
        assertEquals(0, wins("hide.seek", m.getUniqueId()), "B was never found");
        assertEquals(sorted(List.of("times 20/80/20", "title §9GAME OVER", "subtitle M found you but not all players.")),
                sorted(a.takeTitleParts()));
    }

    /** R39: Hide and Seek no longer resets names at the round end, so a nickname set during the round stays. */
    @Test
    void aNicknameSetMidRoundSurvivesTheRoundEnd() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        HideAndSeekGame game = hidingRound3(m, a, b);
        a.displayName(Component.text("Strider"));         // another plugin renames them while they hide
        b.playerListName(Component.text("[Seeker] B"));

        ticks(100 + 30 * 20);                              // the round runs out

        assertFalse(game.isSeeking());
        assertEquals("Strider", plain(a.displayName()));
        assertEquals("[Seeker] B", plain(b.playerListName()));
    }

    // ------------------------------------------------- fix round 3 (R45)

    private void assertNoWins(RecordingPlayer... players) {
        for (RecordingPlayer p : players) {
            assertEquals(0, wins("hide.seek", p.getUniqueId()), p.getName() + " has a seek win");
            assertEquals(0, wins("hide.hide", p.getUniqueId()), p.getName() + " has a hide win");
        }
    }

    /**
     * R45: a server stop closes the games without a result. 2.6.3 had no onDisable and recorded nothing; only a
     * {@code /game end} decides a running round (R43). Here one game is mid-round with the seeker taken out first,
     * and the other has a seeker chosen for a round that never started.
     */
    @Test
    void serverStopRecordsNoWins() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            p.setGameMode(GameMode.SURVIVAL);
        }
        HideAndSeekGame g1 = gameWith("g1", m, a, b, c);
        run(m, "game seeker M");
        run(m, "game hide 20 30 5");
        ticks(2);
        startSeeking();
        a.setLocation(at(6, 0));
        moveTo(m, at(5.5, 0));            // A is found; B and C are not
        RecordingPlayer m2 = member("M2", 500, 500);
        RecordingPlayer q = member("Q", 500, 500);
        HideAndSeekGame g2 = gameWith("g2", m2, q);
        run(m2, "game seeker Q");

        plugin.endAllGamesForShutdown();

        assertTrue(g1.hasEnded() && g2.hasEnded());
        assertNoWins(m, a, b, c, m2, q);
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            assertEquals(GameMode.SURVIVAL, p.getGameMode(), p.getName() + " is still put back");
        }
    }

    /** R45: the same when the game ends on its own because its manager stayed offline. */
    @Test
    void managerOfflineEndRecordsNoWins() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        HideAndSeekGame game = gameWith("g1", m, a, b, c);
        run(m, "game seeker B");
        run(m, "game hide 20 400 5");      // a long round, still on when the game ends
        ticks(2);
        startSeeking();
        m.disconnect();                     // the manager goes (a hider: counts as found)

        ticks(6000);                        // the manager check runs every 3000 ticks and ends at the second miss

        assertTrue(game.hasEnded(), "the game ended on its own");
        assertNoWins(m, a, b, c);
    }

    // ------------------------------------------------- final wave (P61)

    /**
     * P61 (m6): M with A and B in a game, B chosen as the next seeker, and no round started. Whatever takes B or the
     * game away now, there was no round, so nobody wins and no round-end titles go out. The earlier code recorded a
     * seek win for B, as if B had found everybody.
     */
    private void assertNoRoundEnd(java.util.function.BiConsumer<RecordingPlayer, RecordingPlayer> away) {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        HideAndSeekGame game = gameWith("g1", m, a, b);
        run(m, "game seeker B");
        assertTrue(game.isSeeker(b.getUniqueId()));
        for (RecordingPlayer p : List.of(m, a, b)) {
            p.takeTitleParts();
        }

        away.accept(m, b);

        assertNoWins(m, a, b);
        for (RecordingPlayer p : List.of(m, a, b)) {
            List<String> titles = p.takeTitleParts();
            assertTrue(titles.stream().noneMatch(t -> t.contains("YOU WON") || t.contains("GAME OVER")),
                    p.getName() + ": " + titles);
        }
    }

    @Test
    void aSeekerChosenInAdvanceWhoLeavesGetsNoSeekWin() {
        assertNoRoundEnd((m, b) -> run(b, "game leave"));
    }

    @Test
    void aSeekerChosenInAdvanceWhoIsKickedGetsNoSeekWin() {
        assertNoRoundEnd((m, b) -> run(m, "game kick B"));
    }

    @Test
    void aSeekerChosenInAdvanceWhoQuitsGetsNoSeekWin() {
        assertNoRoundEnd((m, b) -> b.disconnect());
    }

    @Test
    void aGameEndWithASeekerChosenInAdvanceGivesNoSeekWin() {
        assertNoRoundEnd((m, b) -> run(m, "game end"));
    }
}
