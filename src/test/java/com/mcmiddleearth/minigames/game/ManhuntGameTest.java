package com.mcmiddleearth.minigames.game;

import com.mcmiddleearth.minigames.core.HandedOutItems;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.testutil.LegacyReaders;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import com.mcmiddleearth.minigames.testutil.RecordingPlayer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Color;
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
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.util.Vector;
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
 * Manhunt on the shared layer (Task 19). The characterisation tests pin 2.6.3's Manhunt as the survey records it
 * (games.md §2.5, §3.5, §4.6); the fix tests pin fixes 1.14 and 1.16 (with R22, R36, R38 and R39). A game runs for
 * real here: the hiding and seeking phases run on the scheduler, and moves, clicks and quits are fired as events.
 */
class ManhuntGameTest extends MiniGamesTest {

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

    /** The player comes back after a quit, as a new object with the same UUID. */
    private RecordingPlayer rejoin(RecordingPlayer gone, double x, double z) {
        RecordingPlayer back = new RecordingPlayer(server, gone.getName(), gone.getUniqueId());
        server.addPlayer(back);
        back.setLocation(at(x, z));
        back.setOp(true);
        return back;
    }

    private ManhuntGame game(String name) {
        return (ManhuntGame) plugin.games().byName(name).orElseThrow();
    }

    /** The manager creates a game at their own place, and the others join it. */
    private ManhuntGame gameWith(String name, RecordingPlayer manager, RecordingPlayer... others) {
        run(manager, "game create manhunt " + name);
        for (RecordingPlayer other : others) {
            run(other, "game join " + name);
        }
        return game(name);
    }

    /** A manager M and three players, B the hunter: the hiding phase (5 s) has started, seeking (30 s) has not. */
    private ManhuntGame huntingRound(RecordingPlayer m, RecordingPlayer a, RecordingPlayer b, RecordingPlayer c) {
        ManhuntGame game = gameWith("g1", m, a, b, c);
        run(m, "game hunter B");
        run(m, "game hunt 20 30 5");
        ticks(2);
        return game;
    }

    /** From the hiding phase on to the seeking phase (hide time 5 s). */
    private void startSeeking() {
        ticks(100);
    }

    private void ticks(int n) {
        server.getScheduler().performTicks(n);
    }

    private void moveTo(RecordingPlayer p, Location to) {
        Location from = p.getLocation();
        p.setLocation(to);
        server.getPluginManager().callEvent(new PlayerMoveEvent(p, from, to));
    }

    /** The hunter B finds A, C and M one after the other, which ends the round. */
    private void findAll(RecordingPlayer m, RecordingPlayer a, RecordingPlayer b, RecordingPlayer c) {
        a.setLocation(at(6, 0));
        c.setLocation(at(-6, 0));
        m.setLocation(at(0, 6));
        moveTo(b, at(5.5, 0));
        moveTo(b, at(-5.5, 0));
        moveTo(b, at(0, 5.5));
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

    private static ItemStack named(Material type, String name) {
        ItemStack item = new ItemStack(type);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name));
        item.setItemMeta(meta);
        return item;
    }

    private static String nameOf(ItemStack item) {
        if (item == null || !item.hasItemMeta() || item.getItemMeta().displayName() == null) {
            return null;
        }
        return plain(item.getItemMeta().displayName());
    }

    /** How many of this material the player has, armour, off-hand and storage together. */
    private static int count(PlayerInventory inventory, Material type) {
        int n = 0;
        for (ItemStack item : inventory.getContents()) {
            if (item != null && item.getType() == type) {
                n += item.getAmount();
            }
        }
        return n;
    }

    /** Dresses the player in their own named armour. */
    private static void ownArmour(Player p, String owner) {
        p.getInventory().setHelmet(named(Material.DIAMOND_HELMET, owner + "'s helmet"));
        p.getInventory().setChestplate(named(Material.IRON_CHESTPLATE, owner + "'s chestplate"));
        p.getInventory().setLeggings(named(Material.GOLDEN_LEGGINGS, owner + "'s leggings"));
        p.getInventory().setBoots(named(Material.CHAINMAIL_BOOTS, owner + "'s boots"));
    }

    /** The player wears their own armour, once, and nothing the game gave them is left anywhere. */
    private static void assertOwnArmour(Player p, String owner) {
        PlayerInventory inventory = p.getInventory();
        assertEquals(owner + "'s helmet", nameOf(inventory.getHelmet()), p.getName());
        assertEquals(owner + "'s chestplate", nameOf(inventory.getChestplate()), p.getName());
        assertEquals(owner + "'s leggings", nameOf(inventory.getLeggings()), p.getName());
        assertEquals(owner + "'s boots", nameOf(inventory.getBoots()), p.getName());
        for (Material own : List.of(Material.DIAMOND_HELMET, Material.IRON_CHESTPLATE, Material.GOLDEN_LEGGINGS,
                                    Material.CHAINMAIL_BOOTS)) {
            assertEquals(1, count(inventory, own), p.getName() + ": one " + own);
        }
    }

    private static void assertNothingHandedOutLeft(Player p) {
        PlayerInventory inventory = p.getInventory();
        for (Material handedOut : List.of(Material.LEATHER_HELMET, Material.LEATHER_CHESTPLATE,
                Material.LEATHER_LEGGINGS, Material.LEATHER_BOOTS, Material.SKELETON_SKULL, Material.CARROT,
                Material.FIRE_CHARGE)) {
            assertEquals(0, count(inventory, handedOut), p.getName() + " still has " + handedOut);
        }
        for (ItemStack item : inventory.getContents()) {
            assertFalse(HandedOutItems.isMarked(item), p.getName() + " still has a marked item: " + item);
        }
    }

    /** The white leather armour Manhunt dresses a hider in. */
    private static void assertWhiteLeather(Player p) {
        PlayerInventory inventory = p.getInventory();
        assertWhite(inventory.getChestplate(), Material.LEATHER_CHESTPLATE, p);
        assertWhite(inventory.getLeggings(), Material.LEATHER_LEGGINGS, p);
        assertWhite(inventory.getBoots(), Material.LEATHER_BOOTS, p);
    }

    private static void assertWhite(ItemStack item, Material type, Player p) {
        assertNotNull(item, p.getName() + " wears no " + type);
        assertEquals(type, item.getType(), p.getName());
        assertEquals(Color.WHITE, ((LeatherArmorMeta) item.getItemMeta()).getColor(), p.getName());
    }

    private PlayerInteractEvent rightClickAir(RecordingPlayer p) {
        PlayerInteractEvent use = new PlayerInteractEvent(p, Action.RIGHT_CLICK_AIR,
                p.getInventory().getItemInMainHand(), null, BlockFace.SELF);
        server.getPluginManager().callEvent(use);
        return use;
    }

    // ------------------------------------------------- characterisation tests

    @Test
    void huntersChosenAndHidersFound() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        ManhuntGame game = gameWith("g1", m, a, b, c);
        assertTrue(game.joinAllowed(), "a game is announced when it is created, and open between rounds");
        assertEquals("§aManhunt", game.getBossBar().getTitle());
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            plainMessages(p);
        }

        run(m, "game hunter B");

        assertEquals(List.of("[MiniGames] B will be one of the next hunter."), plainMessages(m));
        assertEquals(List.of("[MiniGames] You are assigned to be one of the next seeker."), plainMessages(b));
        run(a, "game hunterlist");
        assertEquals(List.of("[MiniGames] These are the seekers:", "[MiniGames] [B]"), plainMessages(a));
        run(m, "game hunter B");
        assertEquals(List.of("[MiniGames] This player is already a seeker."), plainMessages(b),
                "2.6.3 tells the hunter, not the manager");
        assertEquals(List.of("[MiniGames] B will be one of the next hunter."), plainMessages(m));
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            p.takeTitleParts();
        }

        // hiding phase
        run(m, "game hunt 20 30 5");
        ticks(2);

        assertTrue(game.isHiding());
        assertFalse(game.isSeeking());
        assertEquals("§eManhunt: Hiding", game.getBossBar().getTitle());
        assertEquals(List.of("[MiniGames] These are the seekers:", "[MiniGames] [B]",
                "[MiniGames] The radius is 20"), plainMessages(a));
        assertEquals(List.of("[MiniGames] The radius is 20"), plainMessages(b));
        assertEquals(sorted(List.of("times 20/80/20", "title §e RUN!!!", "subtitle  ")), sorted(a.takeTitleParts()));
        assertEquals(List.of(), b.takeTitleParts(), "the hunter gets no title while the others hide");
        for (RecordingPlayer hider : List.of(m, a, c)) {
            assertWhiteLeather(hider);
            assertEquals(Material.LEATHER_HELMET, hider.getInventory().getHelmet().getType(), hider.getName());
            assertEquals(1, count(hider.getInventory(), Material.CARROT), hider.getName() + " gets a carrot");
        }
        assertEquals(Material.FIRE_CHARGE, b.getInventory().getItem(2).getType(), "the hunter's jump item");
        assertNull(b.getInventory().getHelmet(), "the hunter keeps their own (empty) armour");
        assertEquals(80f, b.getLocation().getPitch(), "the hunter is sent to the warp looking down");
        assertEquals("§6<Hunter ", game.getGameChatTag(b));
        assertFalse(game.getGameChatTag(a).startsWith("§6<Hunter"));

        // between the phases a late joiner is refused
        RecordingPlayer late = member("Late", 0, 0);
        plainMessages(late);
        run(late, "game join g1");
        assertFalse(game.isInGame(late.getUniqueId()));
        assertEquals(List.of("[MiniGames] You can't join this game at the moment, try later."), plainMessages(late));

        // the hiders are listed; the hunter is not
        plainMessages(m);
        run(m, "game hiddenlist");
        assertEquals(List.of("[MiniGames] These are the still hidden players:", "[MiniGames] [M, A, C]"),
                plainMessages(m));

        // the hunter may not look up while the others hide
        PlayerMoveEvent lookUp = new PlayerMoveEvent(b, b.getLocation(), new Location(world, 0, 64, 0, 0f, 10f));
        server.getPluginManager().callEvent(lookUp);
        assertTrue(lookUp.isCancelled());
        assertEquals(80f, b.getLocation().getPitch());

        // seeking phase
        startSeeking();
        assertTrue(game.isSeeking());
        assertFalse(game.isHiding());
        assertEquals("§eManhunt: Hunting", game.getBossBar().getTitle());
        assertEquals(sorted(List.of("times 20/80/20", "title §e HUNT!!!", "subtitle  Try to find the other players.")),
                sorted(b.takeTitleParts()));
        assertEquals(sorted(List.of("times 20/80/20", "title §9 RUN!!!", "subtitle The hunters are hunting.")),
                sorted(a.takeTitleParts()));

        // finding hiders: within one block of a hunter
        a.setLocation(at(6, 0));
        c.setLocation(at(-6, 0));
        m.setLocation(at(0, 6));
        plainMessages(a);
        plainMessages(b);
        moveTo(b, at(5.5, 0));
        assertEquals(List.of("[MiniGames] You were found."), plainMessages(a));
        assertEquals(List.of("[MiniGames] B found A."), plainMessages(b));
        assertEquals(Material.SKELETON_SKULL, a.getInventory().getHelmet().getType(), "a found hider wears a skull");
        run(m, "game hiddenlist");
        assertEquals("[MiniGames] [M, C]", plainMessages(m).getLast());

        moveTo(b, at(-5.5, 0));
        moveTo(b, at(0, 5.5));
        // the last hider found: the round stops
        assertFalse(game.isSeeking());
        assertFalse(game.isHiding());
        assertEquals(sorted(List.of("times 20/80/20", "title §6YOU WON", "subtitle You found all players.")),
                sorted(b.takeTitleParts()));
        assertEquals(sorted(List.of("times 20/80/20", "title §9GAME OVER", "subtitle All players were hunted down.")),
                sorted(a.takeTitleParts()));
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            assertEquals(0.0, p.getLocation().distance(at(0, 0)), 0.01, p.getName() + " is back at the warp");
        }
        assertEquals("§eManhunt", game.getBossBar().getTitle());
        assertTrue(game.joinAllowed(), "open again between rounds");
        plainMessages(a);
        run(a, "game hunterlist");
        assertEquals(List.of("[MiniGames] These are the seekers:", "[MiniGames] []"), plainMessages(a),
                "the round end clears the hunters");
        // 2.6.3 takes the leather and the skull only when the player leaves the game
        assertEquals(Material.SKELETON_SKULL, a.getInventory().getHelmet().getType());
        assertWhiteLeather(c);
    }

    @Test
    void jumpBoostApplied() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        a.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 5000, 0));
        ManhuntGame game = huntingRound(m, a, b, c);

        for (RecordingPlayer hider : List.of(m, a, c)) {
            PotionEffect jump = effect(hider, PotionEffectType.JUMP_BOOST);
            assertNotNull(jump, hider.getName() + " jumps higher (2.6.3's JUMP, renamed JUMP_BOOST)");
            assertEquals(2, jump.getAmplifier(), "Jump Boost III");
            assertTrue(jump.getDuration() > 1_000_000, "for good: " + jump.getDuration());
            PotionEffect speed = effect(hider, PotionEffectType.SPEED);
            assertNotNull(speed, hider.getName());
            assertEquals(3, speed.getAmplifier(), "Speed IV");
            assertTrue(speed.getDuration() > 1_000_000);
        }
        assertNull(effect(b, PotionEffectType.JUMP_BOOST), "the hunter does not");
        assertNull(effect(b, PotionEffectType.SPEED));

        startSeeking();
        findAll(m, a, b, c);
        assertFalse(game.isSeeking());
        assertEquals(2, effect(c, PotionEffectType.JUMP_BOOST).getAmplifier(),
                "2.6.3 keeps the effects after the round, until the player leaves");

        run(a, "game leave");
        PotionEffect own = effect(a, PotionEffectType.JUMP_BOOST);
        assertNotNull(own, "the Jump Boost A came with is back");
        assertEquals(0, own.getAmplifier());
        assertNull(effect(a, PotionEffectType.SPEED));
    }

    @Test
    void highscoreManhuntSections() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        ManhuntGame game = huntingRound(m, a, b, c);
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
        assertEquals(sorted(List.of("times 20/80/20", "title §6YOU WON", "subtitle The Hunters didn´t find you.")),
                sorted(c.takeTitleParts()));
        assertEquals(sorted(List.of("times 20/80/20", "title §9GAME OVER",
                "subtitle You were hunted, but not all players")), sorted(a.takeTitleParts()));
        assertEquals(1, wins("manhunt.manhunthide", c.getUniqueId()), "a player still hidden wins as a hider");
        assertEquals(1, wins("manhunt.manhunthide", m.getUniqueId()));
        assertEquals(0, wins("manhunt.manhunthide", a.getUniqueId()));
        assertEquals(0, wins("manhunt.hunt", b.getUniqueId()), "the hunter did not find everybody");

        // second round: the hunter finds everybody
        run(m, "game hunter B");
        run(m, "game hunt 20 30 5");
        ticks(2);
        startSeeking();
        findAll(m, a, b, c);

        assertFalse(game.isSeeking());
        assertEquals(1, wins("manhunt.hunt", b.getUniqueId()), "a hunter who found everybody wins");
        assertEquals(1, wins("manhunt.manhunthide", c.getUniqueId()), "the hider wins of round one stay");
        assertEquals(0, wins("hide.seek", b.getUniqueId()), "Manhunt wins are not Hide and Seek wins");
        YamlConfiguration file = highscores();
        assertTrue(file.isConfigurationSection("manhunt.hunt") && file.isConfigurationSection("manhunt.manhunthide"));
    }

    @Test
    void rightClickFindsAHider() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        ManhuntGame game = huntingRound(m, a, b, c);
        startSeeking();
        a.setLocation(at(3, 0));
        plainMessages(a);
        plainMessages(b);

        PlayerInteractEntityEvent click = new PlayerInteractEntityEvent(b, a);
        server.getPluginManager().callEvent(click);

        assertTrue(click.isCancelled(), "no entity interaction in a game");
        assertEquals(List.of("[MiniGames] You were found."), plainMessages(a));
        assertEquals(List.of("[MiniGames] B found A."), plainMessages(b));
        assertEquals(Material.SKELETON_SKULL, a.getInventory().getHelmet().getType());
        run(m, "game hiddenlist");
        assertEquals("[MiniGames] [M, C]", plainMessages(m).getLast());
        assertTrue(game.isSeeking());

        // a hider clicking a hider finds nobody
        server.getPluginManager().callEvent(new PlayerInteractEntityEvent(c, m));
        run(m, "game hiddenlist");
        assertEquals("[MiniGames] [M, C]", plainMessages(m).getLast());
    }

    @Test
    void fireChargeLaunchesTheHunterWithACooldown() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        huntingRound(m, a, b, c);
        startSeeking();
        b.getInventory().setHeldItemSlot(2);
        plainMessages(b);

        PlayerInteractEvent jump = rightClickAir(b);
        assertTrue(jump.useItemInHand() == Event.Result.DENY, "the fire charge is not thrown");
        assertEquals(1.0, b.getVelocity().getY(), 1e-9, "the hunter is launched upwards");

        b.setVelocity(new Vector());
        rightClickAir(b);
        assertEquals(0.0, b.getVelocity().length(), 1e-9, "the jump cools down for 15 s");
        ticks(15 * 20);
        assertEquals(List.of("[MiniGames] Your jump is ready again."), plainMessages(b));
        rightClickAir(b);
        assertEquals(1.0, b.getVelocity().getY(), 1e-9);

        // finding a hider gives the jump back at once
        b.setVelocity(new Vector());
        a.setLocation(at(6, 0));
        moveTo(b, at(5.5, 0));
        b.setVelocity(new Vector());
        rightClickAir(b);
        assertEquals(1.0, b.getVelocity().getY(), 1e-9, "a find refreshes the jump");

        // a hider with a fire charge does not fly
        a.getInventory().setItemInMainHand(new ItemStack(Material.FIRE_CHARGE));
        a.setVelocity(new Vector());
        rightClickAir(a);
        assertEquals(0.0, a.getVelocity().length(), 1e-9);

        // 2.6.3 cancels every interaction of every player of a Manhunt game
        Block door = world.getBlockAt(1, 64, 1);
        PlayerInteractEvent open = new PlayerInteractEvent(c, Action.RIGHT_CLICK_BLOCK, null, door, BlockFace.UP);
        server.getPluginManager().callEvent(open);
        assertEquals(Event.Result.DENY, open.useInteractedBlock());
    }

    @Test
    void lastHunterQuitStopsTheRound() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        ManhuntGame game = huntingRound(m, a, b, c);
        startSeeking();
        for (RecordingPlayer p : List.of(m, a, c)) {
            plainMessages(p);
            p.takeTitleParts();
        }

        b.disconnect();

        assertFalse(game.isSeeking());
        assertTrue(plainMessages(a).contains("[MiniGames] The hunters left."));
        assertTrue(plainMessages(m).contains("[MiniGames] The hunters left."));
        assertTrue(c.takeTitleParts().contains("title §6YOU WON"), "the hiders who were never found win");
        assertEquals(1, wins("manhunt.manhunthide", a.getUniqueId()));
        assertEquals(0, wins("manhunt.hunt", b.getUniqueId()));
        assertTrue(game.joinAllowed());
    }

    @Test
    void sidebarsAndBarShowTheRound() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        ManhuntGame game = gameWith("g1", m, a, b, c);
        Scoreboard board = game.getBoard().getScoreboard();
        assertEquals("PlayerCount", board.getObjective(DisplaySlot.SIDEBAR).getName());
        assertEquals("Game starting", plain(board.getObjective("PlayerCount").displayName()));
        assertEquals(4, board.getObjective("PlayerCount").getScore("§9players ").getScore());
        assertEquals(1.0, game.getBossBar().getProgress());
        assertTrue(game.getBossBar().getPlayers().containsAll(List.of(m, a, b, c)));

        run(m, "game hunter B");
        run(m, "game hunt 20 30 5");
        ticks(2);

        Objective hiding = board.getObjective(DisplaySlot.SIDEBAR);
        assertEquals("HidingTime", hiding.getName());
        assertEquals("Game running", plain(hiding.displayName()));
        assertEquals(5, hiding.getScore("§ehiding time remaining: ").getScore());
        ticks(40);
        assertEquals(3, hiding.getScore("§ehiding time remaining: ").getScore(), "one second per 20 ticks");
        assertTrue(game.getBossBar().getProgress() < 1.0, "the bar drains");

        ticks(60);
        Objective seeking = board.getObjective(DisplaySlot.SIDEBAR);
        assertEquals("SeekingTime", seeking.getName());
        assertEquals("Game running", plain(seeking.displayName()));
        assertEquals(30, seeking.getScore("§eseeking time remaining: ").getScore(), 2);
        assertEquals(3, seeking.getScore("§chidden Players: ").getScore());
        assertEquals(0, seeking.getScore("§alocated Players: ").getScore());
        a.setLocation(at(6, 0));
        moveTo(b, at(5.5, 0));
        assertEquals(2, seeking.getScore("§chidden Players: ").getScore());
        assertEquals(1, seeking.getScore("§alocated Players: ").getScore());

        ticks(30 * 20);
        assertFalse(game.isSeeking());
        Objective after = board.getObjective(DisplaySlot.SIDEBAR);
        assertEquals("PlayerCount", after.getName());
        assertEquals("Game finished", plain(after.displayName()));
        // 2.6.3 leaves two debug titles on the hidden objectives (games.md §3.5); nobody sees them
        assertEquals("Test", plain(board.getObjective("HidingTime").displayName()));
        assertEquals("Test2", plain(board.getObjective("SeekingTime").displayName()));

        run(m, "game leave");
        assertFalse(game.getBossBar().getPlayers().contains(m), "a player who leaves loses the bar");
    }

    @Test
    void areaLimitsFollowThePhase() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        ManhuntGame game = gameWith("g1", m, a, b);
        assertEquals(10, game.allowedRadius(a), "between rounds the radius is 10");
        run(m, "game hunter B");
        run(m, "game hunt 25 30 5");
        ticks(2);
        assertEquals(5, game.allowedRadius(b), "the hunter is caged while the others hide");
        assertEquals(25, game.allowedRadius(a));
        startSeeking();
        assertEquals(25, game.allowedRadius(b));
        assertEquals(25, game.allowedRadius(a));
        plainMessages(a);
        moveTo(a, at(30, 0));
        assertEquals(List.of("[MiniGames] You are not allowed to leave game area."), plainMessages(a));
    }

    @Test
    void radiusZeroMeansTen() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        ManhuntGame game = gameWith("g1", m, a, b);
        plainMessages(a);

        run(m, "game hunter B");
        run(m, "game hunt 0 30 5");
        ticks(2);

        assertEquals(10, game.allowedRadius(a));
        assertTrue(plainMessages(a).contains("[MiniGames] The radius is 10"));
    }

    @Test
    void randomHuntersNeedFourPlayers() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        ManhuntGame game = gameWith("g1", m, a, b);
        plainMessages(m);

        run(m, "game hunt 20 30 5");
        ticks(2);

        assertFalse(game.isHiding(), "three random hunters need a fourth player to hunt");
        assertEquals(List.of("[MiniGames] There needs to be at least 1 hunted player."), plainMessages(m));

        RecordingPlayer c = member("C", 0, 0);
        run(c, "game join g1");
        run(m, "game hunt 20 30 5");
        ticks(2);

        assertTrue(game.isHiding());
        plainMessages(m);
        run(m, "game hiddenlist");
        List<String> hidden = plainMessages(m);
        assertEquals(2, hidden.size());
        assertEquals(1, hidden.get(1).split(",").length, "three hunters and one hider: " + hidden);
        int charges = 0;
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            charges += count(p.getInventory(), Material.FIRE_CHARGE);
        }
        assertEquals(3, charges, "each hunter has a fire charge");
    }

    @Test
    void ghastTearAndUpCommandsAreBlockedForTheRound() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        RecordingPlayer outsider = member("Out", 50, 50);
        ManhuntGame game = huntingRound(m, a, b, c);
        assertTrue(game.isHiding());
        outsider.getInventory().setItemInMainHand(new ItemStack(Material.GHAST_TEAR));

        PlayerInteractEvent free = new PlayerInteractEvent(outsider, Action.RIGHT_CLICK_AIR,
                outsider.getInventory().getItemInMainHand(), null, BlockFace.SELF);
        server.getPluginManager().callEvent(free);
        assertNotEquals(Event.Result.DENY, free.useItemInHand(), "players outside the game are left alone");

        for (String command : List.of("/up", "//up 5")) {
            PlayerCommandPreprocessEvent blocked = new PlayerCommandPreprocessEvent(a, command);
            server.getPluginManager().callEvent(blocked);
            assertTrue(blocked.isCancelled(), command);
            PlayerCommandPreprocessEvent hunterBlocked = new PlayerCommandPreprocessEvent(b, command);
            server.getPluginManager().callEvent(hunterBlocked);
            assertTrue(hunterBlocked.isCancelled(), command);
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
        ManhuntGame game = huntingRound(m, a, b, member("C", 0, 0));
        assertTrue(game.isHiding());

        run(m, "game end");
        ticks(1000);

        assertFalse(game.isSeeking(), "the seeking task never ran");
        for (RecordingPlayer p : List.of(m, a, b)) {
            assertTrue(p.takeTitleParts().stream().noneMatch(t -> t.contains("HUNT!!!")), p.getName());
        }
        PlayerCommandPreprocessEvent up = new PlayerCommandPreprocessEvent(a, "/up");
        server.getPluginManager().callEvent(up);
        assertFalse(up.isCancelled(), "the game's listener is gone");
    }

    @Test
    void gameModeFlightAndScoreboardRestoredAfterEnd() {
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
        ManhuntGame game = huntingRound(m, a, b, c);
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            assertEquals(GameMode.ADVENTURE, p.getGameMode(), p.getName());
            assertFalse(p.getAllowFlight(), p.getName() + " can't fly in a Manhunt game");
            assertSame(game.getBoard().getScoreboard(), p.getScoreboard());
        }
        startSeeking();

        run(m, "game end");

        Scoreboard main = server.getScoreboardManager().getMainScoreboard();
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            assertEquals(GameMode.SURVIVAL, p.getGameMode(), p.getName());
            assertTrue(p.getAllowFlight(), p.getName());
            assertSame(main, p.getScoreboard(), p.getName());
            assertNull(effect(p, PotionEffectType.SPEED), p.getName() + " keeps no speed");
            assertNull(effect(p, PotionEffectType.JUMP_BOOST), p.getName() + " keeps no jump boost");
        }
        assertTrue(a.isFlying());
        assertTrue(a.isGlowing());
        assertTrue(game.hasEnded());
        assertFalse(plugin.games().byName("g1").isPresent());
    }

    /**
     * Fix 1.16 as Task 6 made it, pinned here. 2.6.3 set the four armour slots of a player who left to air, their own
     * armour included, hunters' too (ManhuntGame.java:271-274 at a962100). Now the leaver gets their own armour back,
     * and the others, still in the game, keep what they wear.
     */
    @Test
    void leaveRestoresOnlyTheLeaversArmour() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        RecordingPlayer d = member("D", 0, 0);
        for (RecordingPlayer p : List.of(a, b, c, d)) {
            ownArmour(p, p.getName());
        }
        ManhuntGame game = gameWith("g1", m, a, b, c, d);
        run(m, "game hunter B");
        run(m, "game hunter D");
        run(m, "game hunt 20 30 5");
        ticks(2);
        startSeeking();
        assertWhiteLeather(a);
        assertWhiteLeather(c);

        run(a, "game leave");     // a hider
        run(d, "game leave");     // a hunter

        assertOwnArmour(a, "A");
        assertOwnArmour(d, "D");
        assertWhiteLeather(c);
        assertEquals(Material.LEATHER_HELMET, c.getInventory().getHelmet().getType(), "C still hides in leather");
        assertOwnArmour(b, "B");
        assertTrue(game.isSeeking(), "B still hunts");
    }

    // ------------------------------------------------------------ fix tests

    /**
     * Fix 1.16 with R22: the leather armour, the skull of a found hider and the carrot are marked as handed out, so
     * the snapshot takes them back. 2.6.3 destroyed the hiders' own armour; unmarked, the restore would move the
     * leather into the inventory (R36) instead of taking it back.
     */
    @Test
    void hidersGetOwnArmourBackAtEnd() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        for (RecordingPlayer p : List.of(m, a, c)) {
            ownArmour(p, p.getName());
        }
        a.getInventory().setItem(7, new ItemStack(Material.CARROT, 5));
        ManhuntGame game = huntingRound(m, a, b, c);
        assertWhiteLeather(a);
        startSeeking();
        a.setLocation(at(6, 0));
        c.setLocation(at(-6, 0));
        m.setLocation(at(0, 6));
        moveTo(b, at(5.5, 0));          // A is found and wears the skull; C and M are not found
        assertEquals(Material.SKELETON_SKULL, a.getInventory().getHelmet().getType());
        ticks(30 * 20);
        assertFalse(game.isSeeking());

        // a second round dresses the hiders again over the game's own items, and never holds those
        run(m, "game hunter B");
        run(m, "game hunt 20 30 5");
        ticks(2);
        assertWhiteLeather(a);
        assertEquals(Material.LEATHER_HELMET, a.getInventory().getHelmet().getType());

        run(m, "game end");

        for (RecordingPlayer hider : List.of(m, a, c)) {
            assertOwnArmour(hider, hider.getName());
        }
        assertNothingHandedOutLeft(m);
        assertNothingHandedOutLeft(c);
        assertNothingHandedOutLeft(b);
        assertEquals(5, count(a.getInventory(), Material.CARROT), "A's own carrots stay, the game's one goes");
        assertEquals(0, count(a.getInventory(), Material.LEATHER_CHESTPLATE));
        assertEquals(0, count(a.getInventory(), Material.SKELETON_SKULL));
        assertTrue(game.hasEnded());
    }

    /**
     * Fix 1.16 with R22 and R36: the fire charge over hotbar slot 2 is marked, and the item a hunter had there comes
     * back to that slot. 2.6.3 destroyed it. Only hunters' slot 2 is touched: the slot is not declared in
     * {@code slotsUsed()}, so a changed stack in another player's slot 2 is left as it is, never doubled.
     */
    @Test
    void fireChargeSlotRestored() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        RecordingPlayer d = member("D", 0, 0);
        ItemStack lunch = named(Material.BREAD, "Lunch");
        lunch.setAmount(3);
        b.getInventory().setItem(2, lunch);
        d.getInventory().setItem(2, named(Material.STICK, "Wand"));
        a.getInventory().setItem(2, new ItemStack(Material.APPLE, 10));
        ManhuntGame game = gameWith("g1", m, a, b, c, d);
        run(m, "game hunter B");
        run(m, "game hunter D");
        run(m, "game hunt 20 30 5");
        ticks(2);
        assertEquals(Material.FIRE_CHARGE, b.getInventory().getItem(2).getType());
        assertEquals(Material.FIRE_CHARGE, d.getInventory().getItem(2).getType());
        a.getInventory().getItem(2).setAmount(6);     // A eats four apples during the game

        run(d, "game leave");                         // a hunter who leaves gets the slot back at once
        assertEquals("Wand", nameOf(d.getInventory().getItem(2)));
        assertEquals(0, count(d.getInventory(), Material.FIRE_CHARGE));

        startSeeking();
        ticks(30 * 20);
        assertFalse(game.isSeeking());
        // between the rounds B moves the fire charge away and puts a snack of their own into slot 2
        ItemStack charge = b.getInventory().getItem(2);
        b.getInventory().setItem(2, named(Material.COOKIE, "Snack"));
        b.getInventory().setItem(20, charge);
        // a second round never replaces the lunch held from the first: the snack moves into the inventory
        run(m, "game hunter B");
        run(m, "game hunt 20 30 5");
        ticks(2);
        assertEquals(Material.FIRE_CHARGE, b.getInventory().getItem(2).getType());
        assertTrue(b.getInventory().containsAtLeast(named(Material.COOKIE, "Snack"), 1));
        run(m, "game end");

        ItemStack back = b.getInventory().getItem(2);
        assertNotNull(back, "B's slot 2 is filled again");
        assertEquals("Lunch", nameOf(back));
        assertEquals(3, back.getAmount());
        assertEquals(3, count(b.getInventory(), Material.BREAD), "the lunch is neither lost nor doubled");
        assertEquals(1, count(b.getInventory(), Material.COOKIE), "the snack is kept");
        assertEquals(0, count(b.getInventory(), Material.FIRE_CHARGE));
        assertNothingHandedOutLeft(b);
        assertEquals(6, count(a.getInventory(), Material.APPLE), "a hider's slot 2 is not rolled back");
        assertTrue(game.hasEnded());
    }

    /**
     * R36: what a hider wears when the round starts, and what they put on during it, is never destroyed. 2.6.3 wrote
     * the leather and the skull over it. R51: a helmet put on after joining, which the leather took, comes back on
     * the head, as it was when taken; the earlier snapshot moved it into the inventory to put the join-time bare head
     * back.
     */
    @Test
    void armourPutOnAfterJoiningIsNotLost() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        ManhuntGame game = gameWith("g1", m, a, b, c);
        a.getInventory().setHelmet(named(Material.GOLDEN_HELMET, "Cap"));    // put on after joining
        run(m, "game hunter B");
        run(m, "game hunt 20 30 5");
        ticks(2);
        assertEquals(Material.LEATHER_HELMET, a.getInventory().getHelmet().getType());
        startSeeking();
        // A swaps the leather helmet for a disguise of their own
        ItemStack leather = a.getInventory().getHelmet();
        a.getInventory().setHelmet(named(Material.CARVED_PUMPKIN, "Disguise"));
        a.getInventory().addItem(leather);
        a.setLocation(at(6, 0));
        moveTo(b, at(5.5, 0));
        assertEquals(Material.SKELETON_SKULL, a.getInventory().getHelmet().getType());
        assertTrue(a.getInventory().containsAtLeast(named(Material.CARVED_PUMPKIN, "Disguise"), 1),
                "the skull moves the disguise into the inventory");
        ticks(30 * 20);
        assertFalse(game.isSeeking());

        // between the rounds A swaps the skull for a hat of their own; the next round never replaces the Cap held
        ItemStack skull = a.getInventory().getHelmet();
        a.getInventory().setHelmet(named(Material.IRON_HELMET, "Hat"));
        a.getInventory().addItem(skull);
        run(m, "game hunter B");
        run(m, "game hunt 20 30 5");
        ticks(2);
        assertEquals(Material.LEATHER_HELMET, a.getInventory().getHelmet().getType());
        assertTrue(a.getInventory().containsAtLeast(named(Material.IRON_HELMET, "Hat"), 1), "the hat moves aside");

        run(m, "game end");

        PlayerInventory inventory = a.getInventory();
        assertEquals("Cap", nameOf(inventory.getHelmet()), "the Cap the leather took is back on the head");
        assertEquals(1, count(inventory, Material.GOLDEN_HELMET));
        assertTrue(inventory.containsAtLeast(named(Material.CARVED_PUMPKIN, "Disguise"), 1), "the disguise is kept");
        assertEquals(1, count(inventory, Material.CARVED_PUMPKIN));
        assertTrue(inventory.containsAtLeast(named(Material.IRON_HELMET, "Hat"), 1), "the hat is kept");
        assertEquals(1, count(inventory, Material.IRON_HELMET));
        assertNothingHandedOutLeft(a);
        assertTrue(game.hasEnded());
    }

    /**
     * R51: Manhunt takes only what the leather replaces. A hider who stores the armour they joined in before the
     * round gets no second set at the end, and the leather goes; a hunter who stores theirs during the round gets
     * none back either.
     */
    @Test
    void armourStoredBeforeOrDuringTheRoundIsNotDoubled() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        ownArmour(a, "A");
        ownArmour(b, "B");
        ManhuntGame game = gameWith("g1", m, a, b, c);
        a.getInventory().setArmorContents(new ItemStack[4]);   // A, a hider, into a chest before the round
        run(m, "game hunter B");
        run(m, "game hunt 20 30 5");
        ticks(2);
        assertWhiteLeather(a);
        b.getInventory().setArmorContents(new ItemStack[4]);   // B, the hunter, during the round

        run(m, "game end");

        for (RecordingPlayer p : List.of(a, b)) {
            for (Material own : List.of(Material.DIAMOND_HELMET, Material.IRON_CHESTPLATE, Material.GOLDEN_LEGGINGS,
                    Material.CHAINMAIL_BOOTS)) {
                assertEquals(0, count(p.getInventory(), own), p.getName() + ": no second " + own);
            }
            assertNothingHandedOutLeft(p);
        }
        assertTrue(game.hasEnded());
    }

    /**
     * R51: a hider who swaps a piece before the round, the first one going into a chest, gets back the piece the
     * leather took, once, and not the one they joined in.
     */
    @Test
    void armourSwappedBeforeTheRoundComesBackAsTakenOnce() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        ownArmour(a, "A");
        gameWith("g1", m, a, b);
        a.getInventory().setChestplate(named(Material.NETHERITE_CHESTPLATE, "Mail"));   // A's chestplate into a chest
        run(m, "game hunter B");
        run(m, "game hunt 20 30 5");
        ticks(2);

        run(m, "game end");

        PlayerInventory inventory = a.getInventory();
        assertEquals("Mail", nameOf(inventory.getChestplate()), "the chestplate the leather took is back");
        assertEquals(1, count(inventory, Material.NETHERITE_CHESTPLATE));
        assertEquals(0, count(inventory, Material.IRON_CHESTPLATE), "the chestplate A joined in stays in the chest");
        assertEquals("A's helmet", nameOf(inventory.getHelmet()), "the rest comes back as taken");
        assertEquals(1, count(inventory, Material.DIAMOND_HELMET));
        assertNothingHandedOutLeft(a);
    }

    /**
     * Fix 1.14: today's quit rule, a hider who quits counts as found and the hunters win once nobody is hidden
     * (games.md §2.2, §3.5), applies to the player who rejoined. 2.6.3 threw a NullPointerException: the base class
     * had already put the quitter on the main scoreboard, and the game looked for its team there.
     */
    @Test
    void hiderQuitCountsAsFoundAndLastHiderQuitGivesTheHuntersTheWin() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        ManhuntGame game = gameWith("g1", m, a, b);
        run(m, "game hunter M");
        run(m, "game hunt 20 30 5");
        ticks(2);
        startSeeking();
        b.setLocation(at(3, 0));
        a.setLocation(at(-3, 0));
        Objective seeking = game.getBoard().getScoreboard().getObjective("SeekingTime");
        assertEquals(2, seeking.getScore("§chidden Players: ").getScore());

        b.disconnect();
        RecordingPlayer back = rejoin(b, 3, 0);

        assertSame(game.getBoard().getScoreboard(), back.getScoreboard(), "back on the game's board");
        assertTrue(game.isSeeking(), "one hider is left");
        assertEquals(1, seeking.getScore("§chidden Players: ").getScore());
        assertEquals(1, seeking.getScore("§alocated Players: ").getScore());
        plainMessages(m);
        run(m, "game hiddenlist");
        assertEquals("[MiniGames] [A]", plainMessages(m).getLast());
        assertTrue(game.isInGame(b.getUniqueId()), "a player who quits stays in the game");

        moveTo(m, at(3.5, 0));
        assertTrue(plainMessages(m).stream().noneMatch(t -> t.contains("found")), "B is not found twice");
        a.disconnect();

        assertFalse(game.isSeeking(), "the last hider quit: the hunters found everybody");
        assertEquals(1, wins("manhunt.hunt", m.getUniqueId()));
    }

    /**
     * Fix 1.14. A hunter chosen while they are offline was kept as an OfflinePlayer and cast to Player, which threw.
     * By UUID the player who came back hunts: the fire charge, the cage, the title.
     */
    @Test
    void offlinePlayerChosenAsHunterHuntsAfterRejoin() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", new UUID(0, 77), 0, 0);
        ManhuntGame game = gameWith("g1", m, a, b);
        b.disconnect();
        plainMessages(m);
        run(m, "game hunter B");
        assertEquals(List.of("[MiniGames] B will be one of the next hunter."), plainMessages(m));
        RecordingPlayer back = rejoin(b, 0, 0);

        run(m, "game hunt 20 30 5");
        ticks(2);

        assertTrue(game.isHiding());
        assertEquals(Material.FIRE_CHARGE, back.getInventory().getItem(2).getType(),
                "the player who came back is the hunter");
        assertEquals(80f, back.getLocation().getPitch());
        assertEquals("§6<Hunter ", game.getGameChatTag(back));
        run(m, "game hiddenlist");
        assertEquals("[MiniGames] [M, A]", plainMessages(m).getLast());
        startSeeking();
        assertTrue(back.takeTitleParts().contains("title §e HUNT!!!"));
    }

    /**
     * Fix 1.14, found with it: the random hunters were an index into the online players taken from the size of all
     * the players, offline ones included, which threw for a game with absent players.
     */
    @Test
    void randomHuntersAreChosenAmongTheOnlinePlayers() {
        RecordingPlayer m = member("M", 0, 0);
        List<RecordingPlayer> here = new ArrayList<>();
        for (String name : List.of("A", "C", "D")) {
            here.add(member(name, 0, 0));
        }
        List<RecordingPlayer> away = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            away.add(member("Away" + i, 0, 0));
        }
        List<RecordingPlayer> others = new ArrayList<>(here);
        others.addAll(away);
        ManhuntGame game = gameWith("g1", m, others.toArray(new RecordingPlayer[0]));
        for (RecordingPlayer p : away) {
            p.disconnect();
        }

        for (int round = 0; round < 30; round++) {
            game.hiding(10);
            plainMessages(m);
            run(m, "game hunterlist");
            String hunters = plainMessages(m).getLast();
            assertTrue(game.isHiding(), "round " + round);
            assertFalse(hunters.contains("Away"), "round " + round + ": " + hunters);
            assertEquals(3, hunters.split(",").length, "round " + round + ": " + hunters);
            game.stop();
        }
    }

    /**
     * R38: a hider who leaves or is kicked is no longer hidden, so the hunters can still find everybody. In 2.6.3 the
     * leaver stayed on the hidden list, and the round could only end by the timeout, with no hunt win.
     */
    @Test
    void huntersCanWinAfterAHiderLeaves() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        ManhuntGame game = huntingRound(m, a, b, c);
        startSeeking();

        run(a, "game leave");
        plainMessages(m);
        run(m, "game hiddenlist");
        assertEquals("[MiniGames] [M, C]", plainMessages(m).getLast());
        c.setLocation(at(-6, 0));
        m.setLocation(at(0, 6));
        moveTo(b, at(-5.5, 0));
        moveTo(b, at(0, 5.5));

        assertFalse(game.isSeeking(), "everybody left in the game was found");
        assertEquals(1, wins("manhunt.hunt", b.getUniqueId()));
    }

    /**
     * Fixes 1.5 and 1.16: a server stop in the middle of a round puts the players back as a {@code /game end} does,
     * and schedules nothing. 2.6.3 left the hiders in leather, with infinite Speed and Jump Boost.
     */
    @Test
    void serverStopMidRoundPutsThePlayersBack() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        ownArmour(a, "A");
        ItemStack lunch = named(Material.BREAD, "Lunch");
        b.getInventory().setItem(2, lunch);
        huntingRound(m, a, b, c);
        startSeeking();
        int before = nextTaskId();

        plugin.endAllGamesForShutdown();

        // R35 (m): every task the scheduler makes takes the next id, so the next one shows whether any was made;
        // a count of pending tasks can't, as the stop cancels the round's own
        assertEquals(before + 1, nextTaskId(), "nothing is scheduled");
        assertOwnArmour(a, "A");
        assertEquals("Lunch", nameOf(b.getInventory().getItem(2)));
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            assertNothingHandedOutLeft(p);
            assertNull(effect(p, PotionEffectType.JUMP_BOOST), p.getName());
            assertNull(effect(p, PotionEffectType.SPEED), p.getName());
        }
    }

    /**
     * Review I2: a player offline when the game ends is never taken out by {@code end}, and the snapshot has no
     * record of slot 2, so the item Manhunt held for them died with the game. It goes back when they quit, while
     * they are still there. Here a hunter of round 1, who still has the fire charge, logs off between rounds.
     */
    @Test
    void quittingHunterKeepsTheirSlot2Item() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        ItemStack lunch = named(Material.BREAD, "Lunch");
        lunch.setAmount(3);
        b.getInventory().setItem(2, lunch);
        ManhuntGame game = huntingRound(m, a, b, c);
        startSeeking();
        ticks(30 * 20);
        assertFalse(game.isSeeking());
        assertEquals(Material.FIRE_CHARGE, b.getInventory().getItem(2).getType(), "the charge stays until B leaves");

        b.disconnect();
        assertEquals("Lunch", nameOf(b.getInventory().getItem(2)), "given back while B is still there");
        run(m, "game end");                 // B is away: their snapshot waits for them
        server.addPlayer(b);

        ItemStack back = b.getInventory().getItem(2);
        assertNotNull(back);
        assertEquals("Lunch", nameOf(back));
        assertEquals(3, back.getAmount());
        assertEquals(3, count(b.getInventory(), Material.BREAD), "neither lost nor doubled");
        assertNothingHandedOutLeft(b);
    }

    /**
     * Review I2: the same for a hider who quits during the round (which counts as found): a helmet put on after
     * joining, which the snapshot can't give back, and the chestplate worn at the join, which it can, are both kept
     * once.
     */
    @Test
    void quittingHiderKeepsTheirOwnArmour() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        a.getInventory().setChestplate(named(Material.IRON_CHESTPLATE, "A's chestplate"));
        ManhuntGame game = gameWith("g1", m, a, b, c);
        a.getInventory().setHelmet(named(Material.GOLDEN_HELMET, "Cap"));    // put on after joining
        run(m, "game hunter B");
        run(m, "game hunt 20 30 5");
        ticks(2);
        startSeeking();
        assertWhiteLeather(a);

        a.disconnect();
        assertEquals("Cap", nameOf(a.getInventory().getHelmet()), "given back while A is still there");
        assertEquals("A's chestplate", nameOf(a.getInventory().getChestplate()));
        assertTrue(game.isSeeking(), "M and C still hide");
        run(m, "game end");
        server.addPlayer(a);

        PlayerInventory inventory = a.getInventory();
        assertTrue(inventory.containsAtLeast(named(Material.GOLDEN_HELMET, "Cap"), 1), "the Cap is kept");
        assertEquals(1, count(inventory, Material.GOLDEN_HELMET));
        assertEquals("A's chestplate", nameOf(inventory.getChestplate()));
        assertEquals(1, count(inventory, Material.IRON_CHESTPLATE));
        assertNothingHandedOutLeft(a);
    }

    private void assertNoWins(RecordingPlayer... players) {
        for (RecordingPlayer p : players) {
            assertEquals(0, wins("manhunt.hunt", p.getUniqueId()), p.getName() + " has a hunt win");
            assertEquals(0, wins("manhunt.manhunthide", p.getUniqueId()), p.getName() + " has a hide win");
        }
    }

    /**
     * R45: a server stop closes the game without a result. 2.6.3 had no onDisable and recorded nothing; with the
     * hunter taken out first, the round's stop gave the hiders still hidden a win.
     */
    @Test
    void serverStopRecordsNoWins() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        ManhuntGame game = gameWith("g1", m, a, b, c);
        run(m, "game hunter M");           // the manager joined first, so the end takes the hunter out first
        run(m, "game hunt 20 30 5");
        ticks(2);
        startSeeking();
        a.setLocation(at(6, 0));
        moveTo(m, at(5.5, 0));             // A is found; B and C are not

        plugin.endAllGamesForShutdown();

        assertTrue(game.hasEnded());
        assertNoWins(m, a, b, c);
        assertNothingHandedOutLeft(b);
    }

    /** R45: the same when the game ends on its own because its manager stayed offline. */
    @Test
    void managerOfflineEndRecordsNoWins() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        ManhuntGame game = gameWith("g1", m, a, b, c);
        run(m, "game hunter B");
        run(m, "game hunt 20 400 5");      // a long round, still on when the game ends
        ticks(2);
        startSeeking();
        m.disconnect();                     // the manager goes (a hider: counts as found)

        ticks(6000);                        // the manager check runs every 3000 ticks and ends at the second miss

        assertTrue(game.hasEnded(), "the game ended on its own");
        assertNoWins(m, a, b, c);
    }

    /**
     * R38, R39 and R44. 2.6.3 reset every display name to the plain name at the round end, which wiped nicknames from
     * other plugins. No game changes names in 3.0, so a nickname another plugin sets during the round (a /nick, a
     * prefix after a promotion) survives the round end and the game end.
     */
    @Test
    void aNicknameSetMidRoundSurvivesTheRoundEndAndTheGameEnd() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        a.displayName(Component.text("Aragorn"));
        a.playerListName(Component.text("Strider"));
        ManhuntGame game = huntingRound(m, a, b, c);
        startSeeking();
        a.displayName(Component.text("Elessar"));             // another plugin renames A during the round
        a.playerListName(Component.text("[King] Elessar"));
        findAll(m, a, b, c);
        assertFalse(game.isSeeking(), "the round is over");

        assertEquals("Elessar", plain(a.displayName()), "the round end leaves the name alone");
        assertEquals("[King] Elessar", plain(a.playerListName()));
        assertEquals("M", plain(m.displayName()), "and wipes nobody's");

        run(m, "game end");

        assertEquals("Elessar", plain(a.displayName()), "so does the game end");
        assertEquals("[King] Elessar", plain(a.playerListName()));
    }

    /**
     * 2.6.3's outcome of a {@code /game end} during a round, which depends on the order the players are taken out
     * in (their join order). When the hunter goes first, the round stops with the others still hidden, and they win.
     * When the hunter goes last, the others are out already and nobody wins. A hider taken out leaves the hidden list
     * now (R38), and this pins that it never hands the hunter a win: the hunter has left the list before the round
     * stops.
     */
    @Test
    void endingTheGameMidRoundNeverGivesTheHunterAWin() {
        for (String hunterName : List.of("M", "C")) {   // the hunter is taken out first, then last
            RecordingPlayer m = member(hunterName.equals("M") ? "M" : "M2", 0, 0);
            RecordingPlayer a = member("A" + hunterName, 0, 0);
            RecordingPlayer b = member("B" + hunterName, 0, 0);
            RecordingPlayer c = member("C" + hunterName, 0, 0);
            ManhuntGame game = gameWith("g" + hunterName, m, a, b, c);
            RecordingPlayer hunter = hunterName.equals("M") ? m : c;
            RecordingPlayer other = hunterName.equals("M") ? c : m;
            run(m, "game hunter " + hunter.getName());
            run(m, "game hunt 20 30 5");
            ticks(2);
            startSeeking();
            a.setLocation(at(6, 0));
            moveTo(hunter, at(5.5, 0));       // A is found; B and the other one are not

            run(m, "game end");

            assertTrue(game.hasEnded());
            assertEquals(0, wins("manhunt.hunt", hunter.getUniqueId()), "hunter " + hunterName);
            assertEquals(0, wins("manhunt.manhunthide", a.getUniqueId()), "hunter " + hunterName);
            int hiderWin = hunterName.equals("M") ? 1 : 0;
            assertEquals(hiderWin, wins("manhunt.manhunthide", b.getUniqueId()), "hunter " + hunterName);
            assertEquals(hiderWin, wins("manhunt.manhunthide", other.getUniqueId()), "hunter " + hunterName);
        }
    }

    /**
     * Found with fix 1.14's random pick: {@code /game hunter <n>} with hunters already chosen kept drawing players
     * who were hunters already, for ever, on the main thread, once fewer were left than asked for. R35 (l): the pick
     * is refused when it would leave nobody to hide, counting only the players who aren't hunters yet. Task 19's
     * version of this test let 3 more be picked from the 2 left, so that everybody hunted.
     */
    @Test
    void randomHuntersNeverHangTheServer() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        ManhuntGame game = gameWith("g1", m, a, b, c);
        run(m, "game hunter A");
        run(m, "game hunter B");
        plainMessages(m);

        assertFalse(org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(10),
                () -> game.selectRandomHunter(3)), "only M and C are left to pick: 3 would leave nobody to hide");
        assertEquals(List.of("[MiniGames] There needs to be at least 1 hunted player."), plainMessages(m));
        run(m, "game hunterlist");
        assertEquals("[MiniGames] [A, B]", plainMessages(m).getLast(), "nobody was picked");

        assertTrue(org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(10),
                () -> game.selectRandomHunter(1)), "one of M and C hunts, the other hides");
        plainMessages(m);
        run(m, "game hunterlist");
        String hunters = plainMessages(m).getLast();
        assertEquals(3, hunters.split(",").length, hunters);
        assertTrue(hunters.startsWith("[MiniGames] [A, B, "), hunters);
    }

    /**
     * R35 (k): the hunt wins go to the hunters who are online when the round ends. A hunter chosen while away who is
     * still away gets none; 2.6.3 cast them to a player there, threw, and recorded nothing for anyone.
     */
    @Test
    void huntWinsGoOnlyToOnlineHunters() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        RecordingPlayer d = member("D", 0, 0);
        ManhuntGame game = gameWith("g1", m, a, b, c, d);
        d.disconnect();
        run(m, "game hunter B");
        run(m, "game hunter D");
        run(m, "game hunt 20 30 5");
        ticks(2);
        startSeeking();

        findAll(m, a, b, c);

        assertFalse(game.isSeeking(), "everybody was found");
        assertEquals(1, wins("manhunt.hunt", b.getUniqueId()));
        assertEquals(0, wins("manhunt.hunt", d.getUniqueId()), "D was away");
    }

    /** R35 (l): a round with no hunter online is refused; its hiders would hide from nobody. */
    @Test
    void aRoundWithNoOnlineHunterIsRefused() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        ManhuntGame game = gameWith("g1", m, a, b);
        b.disconnect();
        run(m, "game hunter B");
        plainMessages(m);

        run(m, "game hunt 20 30 5");
        ticks(2);

        assertFalse(game.isHiding());
        assertEquals(List.of("[MiniGames] There needs to be at least 1 online hunter."), plainMessages(m));
        assertNull(effect(a, PotionEffectType.SPEED), "nobody was sent to hide");
    }

    /** R35 (l): a round where every player online hunts is refused, with 2.6.3's text: nobody would hide. */
    @Test
    void aRoundWithNoHiderIsRefused() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        ManhuntGame game = gameWith("g1", m, a);
        run(m, "game hunter M");
        run(m, "game hunter A");
        plainMessages(m);

        run(m, "game hunt 20 30 5");
        ticks(2);

        assertFalse(game.isHiding());
        assertEquals(List.of("[MiniGames] There needs to be at least 1 hunted player."), plainMessages(m));
        ticks(40 * 20);
        assertEquals(0, wins("manhunt.hunt", m.getUniqueId()), "no round, so no win for finding nobody");
    }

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
    }

    private MapLog watchMap(ManhuntGame game) {
        MapLog log = new MapLog();
        game.setMapVisibility(log);
        return log;
    }

    /** R38 (a) for Manhunt: a hider who leaves the game or is kicked is shown on Dynmap again. */
    @Test
    void leavingHiderIsShownOnDynmapAgain() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        ManhuntGame game = gameWith("g1", m, a, b, c);
        MapLog map = watchMap(game);
        run(m, "game hunter B");
        run(m, "game hunt 20 30 5");
        ticks(2);
        assertEquals(List.of("M", "A", "C"), map.hidden);

        run(a, "game leave");
        assertTrue(map.shown.contains("A"), "a hider who leaves is shown again");

        run(m, "game kick C");
        assertTrue(map.shown.contains("C"), "a kicked hider is shown again");
        assertFalse(map.shown.contains("M"), "M still hides");
    }

    /** R38 (a): 2.6.3 showed only the hiders still in the game when the last hunter went, so the order mattered. */
    @Test
    void endInAnyOrderShowsEveryHiderOnDynmap() {
        for (String hunterName : List.of("M", "C")) {   // the hunter is removed first, then last
            RecordingPlayer m = member(hunterName.equals("M") ? "M" : "M2", 0, 0);
            RecordingPlayer a = member("A" + hunterName, 0, 0);
            RecordingPlayer b = member("B" + hunterName, 0, 0);
            RecordingPlayer c = member("C" + hunterName, 0, 0);
            ManhuntGame game = gameWith("g" + hunterName, m, a, b, c);
            MapLog map = watchMap(game);
            RecordingPlayer hunter = hunterName.equals("M") ? m : c;
            run(m, "game hunter " + hunter.getName());
            run(m, "game hunt 20 30 5");
            ticks(2);
            startSeeking();
            List<String> hiders = new ArrayList<>(map.hidden);
            assertEquals(3, hiders.size());

            run(m, "game end");

            for (String hider : hiders) {
                assertTrue(map.shown.contains(hider), hider + " is on the map again (hunter " + hunterName + ")");
            }
        }
    }

    /**
     * R35 (g), checked: a hider who quits counts as found and is shown on Dynmap before they go, while still online,
     * as are the leather and the skull given back then. So no player is hidden on the map while away, and a kick or
     * the end while they are away owes them nothing.
     */
    @Test
    void aHiderWhoQuitsIsShownOnTheMapBeforeGoingOffline() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        ManhuntGame game = gameWith("g1", m, a, b, c);
        MapLog map = watchMap(game);
        run(m, "game hunter B");
        run(m, "game hunt 20 30 5");
        ticks(2);

        a.disconnect();

        assertTrue(map.shown.contains("A"));
        assertFalse(game.isHiddenPlayer(a.getUniqueId()));
        run(m, "game kick A");
        run(m, "game end");
        assertEquals(1, map.shown.stream().filter("A"::equals).count(), "shown once, when A quit");
    }
}
