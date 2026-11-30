package com.mcmiddleearth.minigames.game;

import com.mcmiddleearth.minigames.core.HandedOutItems;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import com.mcmiddleearth.minigames.testutil.RecordingPlayer;
import com.mcmiddleearth.minigames.text.LegacyText;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.inventory.PlayerInventoryViewMock;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Werewolf on the shared layer (Task 20). The characterisation tests pin 2.6.3's Werewolf as the survey records it
 * (games.md §3.6, §4.8); the fix tests pin fixes 1.14, 1.15, 1.16 and 1.18, with R22, R23 and R36. The roles come
 * from a synthetic {@code werewolfConfig.yml} in prod's shape (105 entries, the Village category on two pages).
 */
@SuppressWarnings("deprecation")
class WerewolfGameTest extends MiniGamesTest {

    private static final Path FIXTURE = Path.of("src", "test", "resources", "fixtures", "werewolfConfig.yml");
    private static final Map<String, Integer> CATEGORY_SLOT = Map.of("Wolf", 20, "Village", 22, "Other", 24);

    private static final String ASSIGNED =
            "[MiniGames] The players were assigned a role. Type /game start to start the game and give them their role-book.";
    private static final String TOO_MANY = "[MiniGames] You chose to many roles. Please reduce them!";
    private static final String NO_ROLES_YET =
            "[MiniGames] No roles were given yet. Choose them with /game config and confirm, then type /game start.";
    private static final String LIVING_CHANGED = "[MiniGames] The living players changed since the roles were "
            + "given. Confirm the roles again with /game config, then type /game start.";

    private World world;
    private int nextId = 1;

    @Override
    protected void beforeEnable(Path dataFolder) throws IOException {
        Path config = dataFolder.resolve("Werewolf").resolve("werewolfConfig.yml");
        Files.createDirectories(config.getParent());
        Files.copy(FIXTURE, config);
    }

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
        RecordingPlayer p = new RecordingPlayer(server, name, new UUID(0, nextId++));
        server.addPlayer(p);
        p.setLocation(at(x, z));
        p.setOp(true);
        p.setGameMode(GameMode.SURVIVAL);
        return p;
    }

    /** The player comes back after a quit as a new object with the same UUID, as on a real server. */
    private RecordingPlayer rejoinAsNew(RecordingPlayer gone) {
        RecordingPlayer back = new RecordingPlayer(server, gone.getName(), gone.getUniqueId());
        server.addPlayer(back);
        back.setLocation(gone.getLocation());
        back.setOp(true);
        return back;
    }

    private WerewolfGame game(String name) {
        return (WerewolfGame) plugin.games().byName(name).orElseThrow();
    }

    /** The manager creates a game at their own place, and the others join it. */
    private WerewolfGame gameWith(String name, RecordingPlayer manager, RecordingPlayer... others) {
        run(manager, "game create werewolf " + name);
        WerewolfGame game = game(name);
        seams(game);
        for (RecordingPlayer other : others) {
            run(other, "game join " + name);
        }
        return game;
    }

    /**
     * Paper's book takes components, MockBukkit's can't (its component methods throw), so the game writes its books
     * through this stand-in, which stores the text as § strings, as Paper's legacy book methods read it back.
     */
    private void seams(WerewolfGame game) {
        game.setBookText((meta, title, author, page) -> {
            meta.setTitle(title == null ? null : LegacyText.toSection(title));
            meta.setAuthor(LegacyText.toSection(author));
            meta.addPage(LegacyText.toSection(page));
        });
    }

    private static String plain(Component component) {
        return component == null ? null : PlainTextComponentSerializer.plainText().serialize(component);
    }

    /** The fixture's roles of a category, sorted as the role pages show them. */
    private static List<String> sortedRoles(String category) {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(FIXTURE.toFile());
        List<String> names = new ArrayList<>();
        for (String key : config.getKeys(false)) {
            if (category.equals(config.getString(key + ".category"))) {
                names.add(config.getString(key + ".name"));
            }
        }
        Collections.sort(names);
        return names;
    }

    private static String fixtureValue(String role, String field) {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(FIXTURE.toFile());
        for (String key : config.getKeys(false)) {
            if (role.equals(config.getString(key + ".name"))) {
                return config.getString(key + "." + field);
            }
        }
        throw new AssertionError("no role " + role);
    }

    /**
     * The viewer's open screen with 2.6.3's title identity. On CraftBukkit 1.18 the view handed back the very String
     * given to createInventory, and 2.6.3 compared titles with {@code !=} (WerewolfGame.java:421 at a962100).
     * MockBukkit, like Paper 26.2, builds a new String, so through MockBukkit's own view 2.6.3's check never matches.
     * This view returns the interned literal, so the characterisation tests reach 2.6.3's click logic; 3.0 matches the
     * screen by its holder and ignores the title.
     */
    private static InventoryView screen(Player viewer) {
        Inventory top = viewer.getOpenInventory().getTopInventory();
        return new PlayerInventoryViewMock(viewer, top) {
            @Override
            public String getTitle() {
                return "Configuration";
            }
        };
    }

    private InventoryClickEvent click(Player viewer, int rawSlot, ClickType type) {
        InventoryClickEvent event = new InventoryClickEvent(screen(viewer), InventoryType.SlotType.CONTAINER, rawSlot,
                type, type == ClickType.RIGHT ? InventoryAction.PICKUP_HALF : InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(event);
        return event;
    }

    private static Inventory top(Player viewer) {
        return viewer.getOpenInventory().getTopInventory();
    }

    private static String nameOf(ItemStack item) {
        if (item == null || !item.hasItemMeta() || item.getItemMeta().displayName() == null) {
            return null;
        }
        return plain(item.getItemMeta().displayName());
    }

    /** The slot of the open screen's item with this name. */
    private static int slotNamed(Player viewer, String name) {
        Inventory top = top(viewer);
        for (int slot = 0; slot < top.getSize(); slot++) {
            if (name.equals(nameOf(top.getItem(slot)))) {
                return slot;
            }
        }
        throw new AssertionError("no item named " + name + " on the screen");
    }

    /** Opens the role page that shows the role: the first screen, its category, and the second page if needed. */
    private void openPageOf(RecordingPlayer manager, String role) {
        run(manager, "game config");
        String category = fixtureValue(role, "category");
        click(manager, CATEGORY_SLOT.get(category), ClickType.LEFT);
        if (sortedRoles(category).indexOf(role) >= 45) {
            click(manager, 53, ClickType.LEFT);
        }
    }

    private void addRole(RecordingPlayer manager, String role) {
        openPageOf(manager, role);
        click(manager, slotNamed(manager, role), ClickType.LEFT);
    }

    private void confirm(RecordingPlayer manager) {
        click(manager, 50, ClickType.LEFT);
    }

    /** The manager picks the roles, one each, and confirms. */
    private void assign(RecordingPlayer manager, String... roles) {
        for (String role : roles) {
            addRole(manager, role);
        }
        confirm(manager);
    }

    private static ItemStack named(Material type, String name) {
        ItemStack item = new ItemStack(type);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name));
        item.setItemMeta(meta);
        return item;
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

    private static void assertNothingHandedOutLeft(Player p) {
        PlayerInventory inventory = p.getInventory();
        for (Material handedOut : List.of(Material.SKELETON_SKULL, Material.WRITTEN_BOOK, Material.WRITABLE_BOOK)) {
            assertEquals(0, count(inventory, handedOut), p.getName() + " still has " + handedOut);
        }
        for (ItemStack item : inventory.getContents()) {
            assertFalse(HandedOutItems.isMarked(item), p.getName() + " still has a marked item: " + item);
        }
        assertNull(p.getPotionEffect(PotionEffectType.INVISIBILITY), p.getName() + " is still invisible");
    }

    private static BookMeta book(ItemStack item) {
        assertNotNull(item, "no book");
        return (BookMeta) item.getItemMeta();
    }

    /** The page as 2.6.3 wrote it, a {@code §} string, read back as a component. */
    private static Component page(ItemStack item) {
        return LegacyText.fromSection(book(item).getPage(1));
    }

    private static String roleIn(List<String> messages) {
        for (String message : messages) {
            if (message.startsWith("[MiniGames] The game has begun! Your role is ")) {
                return message.substring("[MiniGames] The game has begun! Your role is ".length(),
                        message.indexOf(". Check your inventory"));
            }
        }
        return null;
    }

    private static String rolesStarted(String role) {
        return "[MiniGames] The game has begun! Your role is " + role + ". Check your inventory for a book stating "
                + "your role. Do not tell anyone your role unless the host tells you otherwise";
    }

    private Scoreboard board(WerewolfGame game) {
        return game.getBoard().getScoreboard();
    }

    private int playerCount(WerewolfGame game) {
        return board(game).getObjective("PlayerCount").getScore("§9players ").getScore();
    }

    private void moveTo(RecordingPlayer p, Location to) {
        Location from = p.getLocation();
        p.setLocation(to);
        server.getPluginManager().callEvent(new PlayerMoveEvent(p, from, to));
    }

    // ------------------------------------------------- characterisation tests

    @Test
    void createAndJoinSetThePlayersUp() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 30, 30);
        RecordingPlayer b = member("B", -40, 10);
        WerewolfGame game = gameWith("w1", m, a, b);

        assertEquals("§eWerewolf", game.getBossBar().getTitle());
        assertEquals(1.0, game.getBossBar().getProgress());
        assertTrue(game.getBossBar().isVisible());
        assertTrue(game.getBossBar().getPlayers().containsAll(List.of(m, a, b)));
        for (RecordingPlayer p : List.of(a, b)) {
            assertEquals(0.0, p.getLocation().distance(at(0, 0)), 0.01, p.getName() + " is sent to the warp");
            assertEquals(GameMode.ADVENTURE, p.getGameMode(), p.getName());
            assertTrue(p.isSilent(), p.getName());
        }
        assertEquals(GameMode.SURVIVAL, m.getGameMode(), "the manager keeps their game mode");
        assertTrue(m.isSilent(), "2.6.3 makes the manager silent too");
        assertTrue(game.isFlightAllowed());
        assertFalse(game.isGm2Forced());
        assertEquals(Team.OptionStatus.NEVER,
                board(game).getTeam("noCollision").getOption(Team.Option.NAME_TAG_VISIBILITY), "name tags hidden");
        assertEquals(3, playerCount(game));
        Objective sidebar = board(game).getObjective(DisplaySlot.SIDEBAR);
        assertEquals("Game starting", sidebar.getName());
        assertEquals("Game starting", plain(sidebar.displayName()));
        for (RecordingPlayer p : List.of(m, a, b)) {
            assertTrue(sidebar.getScore(p.getName()).isScoreSet(), p.getName() + " is on the sidebar");
            assertEquals(0, sidebar.getScore(p.getName()).getScore());
        }

        // Werewolf has no area limit and no world lock
        plainMessages(a);
        moveTo(a, at(500, 500));
        assertEquals(List.of(), plainMessages(a));
        assertEquals(500.0, a.getLocation().getX(), 0.01);

        // the role screen closes the game to joiners
        assertTrue(game.joinAllowed());
        run(m, "game config");
        assertFalse(game.joinAllowed());
        RecordingPlayer late = member("Late", 0, 0);
        plainMessages(late);
        run(late, "game join w1");
        assertFalse(game.isInGame(late.getUniqueId()));
        assertEquals(List.of("[MiniGames] You can't join this game at the moment, try later."), plainMessages(late));
    }

    @Test
    void configurationScreenLayout() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        gameWith("w1", m, a, b);

        run(m, "game config");

        Inventory main = top(m);
        assertEquals(54, main.getSize());
        assertEquals("Configuration", m.getOpenInventory().getTitle());
        assertEquals(Material.PAPER, main.getItem(20).getType());
        assertEquals("Wolf", nameOf(main.getItem(20)));
        assertEquals("Village", nameOf(main.getItem(22)));
        assertEquals("Other", nameOf(main.getItem(24)));
        assertEquals(Material.PLAYER_HEAD, main.getItem(49).getType());
        assertEquals(2, main.getItem(49).getAmount(), "two players without a role; the manager plays no role");
        assertEquals("Players without roles", nameOf(main.getItem(49)));
        assertEquals(Material.SLIME_BALL, main.getItem(50).getType());
        assertEquals("confirm", nameOf(main.getItem(50)));

        // categories open on a left click only
        click(m, 22, ClickType.RIGHT);
        assertEquals("Village", nameOf(top(m).getItem(22)));
        click(m, 22, ClickType.LEFT);

        List<String> village = sortedRoles("Village");
        assertEquals(50, village.size());
        Inventory first = top(m);
        for (int slot = 0; slot < 45; slot++) {
            assertEquals(Material.BOOK, first.getItem(slot).getType(), "slot " + slot);
            assertEquals(village.get(slot), nameOf(first.getItem(slot)), "slot " + slot);
        }
        assertEquals(Material.NAME_TAG, first.getItem(53).getType());
        assertEquals("next Page", nameOf(first.getItem(53)));
        assertEquals(Material.MAGMA_CREAM, first.getItem(48).getType());
        assertEquals("back", nameOf(first.getItem(48)));
        assertEquals(2, first.getItem(49).getAmount());
        assertEquals("confirm", nameOf(first.getItem(50)));

        click(m, 53, ClickType.LEFT);
        Inventory second = top(m);
        for (int slot = 0; slot < 5; slot++) {
            assertEquals(village.get(45 + slot), nameOf(second.getItem(slot)), "slot " + slot);
        }
        assertNull(second.getItem(5));
        assertEquals(Material.NAME_TAG, second.getItem(45).getType());
        assertEquals("last Page", nameOf(second.getItem(45)));
        assertEquals("back", nameOf(second.getItem(48)));
        assertNull(second.getItem(53), "no third page");

        click(m, 45, ClickType.LEFT);
        assertEquals(village.get(0), nameOf(top(m).getItem(0)), "back on the first page");
        click(m, 48, ClickType.LEFT);
        assertEquals("Wolf", nameOf(top(m).getItem(20)), "back on the first screen");

        // a category with fewer than 46 roles has no second page
        click(m, 20, ClickType.LEFT);
        List<String> wolf = sortedRoles("Wolf");
        assertEquals(wolf.get(0), nameOf(top(m).getItem(0)));
        assertEquals(wolf.get(29), nameOf(top(m).getItem(29)));
        assertNull(top(m).getItem(30));
        assertNull(top(m).getItem(53));
    }

    @Test
    void rolesAreCountedAndGivenOutAtStart() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        WerewolfGame game = gameWith("w1", m, a, b);

        openPageOf(m, "Seer");
        int seer = slotNamed(m, "Seer");
        click(m, seer, ClickType.LEFT);
        assertEquals(Material.WRITTEN_BOOK, top(m).getItem(seer).getType(), "a chosen role");
        assertEquals(1, top(m).getItem(seer).getAmount());
        assertEquals(Material.PLAYER_HEAD, top(m).getItem(49).getType());
        assertEquals(1, top(m).getItem(49).getAmount(), "one player is left without a role");
        click(m, seer, ClickType.LEFT);
        assertEquals(2, top(m).getItem(seer).getAmount(), "the role twice");
        assertEquals(Material.SKELETON_SKULL, top(m).getItem(49).getType(), "no player is left without a role");
        click(m, seer, ClickType.RIGHT);
        assertEquals(1, top(m).getItem(seer).getAmount());
        assertEquals(Material.PLAYER_HEAD, top(m).getItem(49).getType());
        assertEquals(1, top(m).getItem(49).getAmount());
        click(m, seer, ClickType.RIGHT);
        assertEquals(Material.BOOK, top(m).getItem(seer).getType(), "no longer chosen");
        click(m, seer, ClickType.RIGHT);
        assertEquals(Material.BOOK, top(m).getItem(seer).getType(), "a right click on an unchosen role does nothing");
        assertEquals(2, top(m).getItem(49).getAmount());
        click(m, seer, ClickType.LEFT);
        click(m, 48, ClickType.LEFT);
        assertEquals(1, top(m).getItem(49).getAmount(), "the first screen counts the same");
        addRole(m, "Alpha Wolf");
        plainMessages(m);

        confirm(m);

        assertEquals(InventoryType.CRAFTING, m.getOpenInventory().getType(), "the screen closes");
        assertEquals(List.of(ASSIGNED), plainMessages(m));
        for (RecordingPlayer p : List.of(m, a, b)) {
            plainMessages(p);
        }

        run(m, "game start");

        List<String> aSaid = plainMessages(a);
        List<String> bSaid = plainMessages(b);
        assertEquals(Set.of("Seer", "Alpha Wolf"), new HashSet<>(List.of(roleIn(aSaid), roleIn(bSaid))));
        assertEquals(List.of(rolesStarted(roleIn(aSaid)), "[MiniGames] The game was started."), aSaid);
        assertEquals(List.of("[MiniGames] The game was started."), plainMessages(m));
        for (RecordingPlayer p : List.of(a, b)) {
            String role = roleIn(p == a ? aSaid : bSaid);
            ItemStack roleBook = p.getInventory().getItem(5);
            assertEquals(Material.WRITTEN_BOOK, roleBook.getType(), p.getName());
            assertEquals(role, book(roleBook).getTitle());
            assertEquals("Minigame", book(roleBook).getAuthor());
            assertEquals(fixtureValue(role, "description").replace("<br>", "\n"), plain(page(roleBook)));
            ItemStack will = p.getInventory().getItem(6);
            assertEquals(Material.WRITABLE_BOOK, will.getType(), p.getName());
            assertEquals("Will", nameOf(will));
        }
        assertNull(m.getInventory().getItem(5), "the manager gets no book");
        Objective sidebar = board(game).getObjective(DisplaySlot.SIDEBAR);
        assertEquals("Game starting", sidebar.getName());
        assertEquals("Game running", plain(sidebar.displayName()));
    }

    /** 2.6.3 gives a player without a role a book with no title, whose page reads "null". */
    @Test
    void aPlayerWithoutARoleGetsTheNullBook() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        gameWith("w1", m, a, b);
        assign(m, "Seer");
        plainMessages(a);
        plainMessages(b);

        run(m, "game start");

        List<String> aSaid = plainMessages(a);
        List<String> bSaid = plainMessages(b);
        RecordingPlayer none = "Seer".equals(roleIn(aSaid)) ? b : a;
        assertEquals("null", roleIn(none == a ? aSaid : bSaid));
        ItemStack nullBook = none.getInventory().getItem(5);
        assertEquals(Material.WRITTEN_BOOK, nullBook.getType());
        assertNull(book(nullBook).getTitle());
        assertEquals("null", plain(page(nullBook)));
    }

    @Test
    void tooManyRolesWarnAndConfirmWaits() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        gameWith("w1", m, a);
        addRole(m, "Seer");
        plainMessages(m);
        openPageOf(m, "Baker");
        assertEquals(List.of(), plainMessages(m));
        click(m, slotNamed(m, "Baker"), ClickType.LEFT);
        assertEquals(Material.SKELETON_SKULL, top(m).getItem(49).getType());
        plainMessages(m);

        click(m, 48, ClickType.LEFT);
        assertEquals(List.of(TOO_MANY), plainMessages(m), "every click on the screen warns");
        confirm(m);

        List<String> said = plainMessages(m);
        assertTrue(said.contains(TOO_MANY), said.toString());
        assertFalse(said.contains(ASSIGNED), said.toString());
        assertEquals(InventoryType.CHEST, m.getOpenInventory().getType(), "the screen stays open");
    }

    @Test
    void votingRules() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        WerewolfGame game = gameWith("w1", m, a, b, c);
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            plainMessages(p);
        }
        Objective suggest = board(game).getObjective("Game starting");
        Objective vote = board(game).getObjective("Suggest");

        run(a, "game vote B");
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            assertEquals(List.of("[MiniGames] B was suggested by A"), plainMessages(p), p.getName());
        }
        assertEquals(1, suggest.getScore("B").getScore());
        run(a, "game vote C");
        assertEquals(List.of("[MiniGames] You already voted on this one."), plainMessages(a));
        run(b, "game vote M");
        assertEquals(List.of("[MiniGames] You can´t suggest the manager."), plainMessages(b));
        run(c, "game vote yay");
        assertEquals(List.of("[MiniGames] You can´t do this right now."), plainMessages(c), "nothing is up for vote");

        run(m, "game vote B");
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            assertEquals(List.of("[MiniGames] B was put up for voting. You can vote yay to see B dead, or nay to "
                    + "pardon them."), plainMessages(p), p.getName());
        }
        assertSame(vote, board(game).getObjective(DisplaySlot.SIDEBAR));
        assertEquals("To be eliminated: B", plain(vote.displayName()));
        assertEquals(0, vote.getScore("yay: ").getScore());
        assertEquals(0, vote.getScore("nay: ").getScore());

        run(a, "game vote yay");
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            assertEquals(List.of("[MiniGames] A voted yay."), plainMessages(p), p.getName());
        }
        assertEquals(1, vote.getScore("yay: ").getScore());
        run(a, "game vote nay");
        assertEquals(List.of("[MiniGames] You already voted on this one."), plainMessages(a));
        run(b, "game vote yay");
        assertEquals(List.of("[MiniGames] You can´t for for yourself."), plainMessages(b));
        run(c, "game vote nay");
        assertEquals(List.of("[MiniGames] C voted nay."), plainMessages(m));
        assertEquals(1, vote.getScore("nay: ").getScore());
        for (RecordingPlayer p : List.of(a, b, c)) {
            plainMessages(p);
        }

        run(m, "game pardon B");
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            assertEquals(List.of("[MiniGames] B was pardoned."), plainMessages(p), p.getName());
        }
        assertSame(suggest, board(game).getObjective(DisplaySlot.SIDEBAR));
        assertEquals("To be eliminated: ?", plain(suggest.displayName()));
        assertEquals(0, suggest.getScore("B").getScore(), "the suggestions are reset");
        run(c, "game vote yay");
        assertEquals(List.of("[MiniGames] You can´t do this right now."), plainMessages(c));
        run(a, "game vote C");
        assertEquals(List.of("[MiniGames] C was suggested by A"), plainMessages(a), "a new round of suggestions");
    }

    @Test
    void eliminationMarksThePlayerDead() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        WerewolfGame game = gameWith("w1", m, a, b, c);
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            plainMessages(p);
        }

        run(m, "game eliminate A");

        for (RecordingPlayer p : List.of(m, a, b, c)) {
            assertEquals(List.of("[MiniGames] A was eliminated from the game."), plainMessages(p), p.getName());
        }
        assertEquals(Material.SKELETON_SKULL, a.getInventory().getHelmet().getType());
        PotionEffect invisible = a.getPotionEffect(PotionEffectType.INVISIBILITY);
        assertNotNull(invisible);
        assertEquals(15, invisible.getAmplifier());
        assertTrue(invisible.getDuration() > 1_000_000 || invisible.isInfinite(), "for good");
        assertFalse(a.isSilent(), "a dead player is heard again");
        run(a, "game vote B");
        assertEquals(List.of("[MiniGames] You are dead."), plainMessages(a));
        run(a, "game vote yay");
        assertEquals(List.of("[MiniGames] You are dead."), plainMessages(a));
        run(b, "game vote A");
        assertEquals(List.of("[MiniGames] This player was already eliminated."), plainMessages(b));

        run(b, "game list");
        assertEquals(List.of("[MiniGames] Alive players:", "[MiniGames] [2]: [B, C]",
                "[MiniGames] Eliminated players:", "[MiniGames] [1]: [A]"), plainMessages(b));

        // eliminating the player up for vote ends the vote
        run(m, "game vote B");
        run(c, "game vote yay");
        run(m, "game eliminate B");
        Objective suggest = board(game).getObjective("Game starting");
        assertSame(suggest, board(game).getObjective(DisplaySlot.SIDEBAR));
        assertEquals("To be eliminated: ?", plain(suggest.displayName()));
        plainMessages(c);
        run(c, "game vote nay");
        assertEquals(List.of("[MiniGames] You can´t do this right now."), plainMessages(c));
    }

    @Test
    void roleInfoGivesTheRoleBook() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        gameWith("w1", m, a);
        plainMessages(a);
        plainMessages(m);

        run(a, "game roleinfo Snow Queen");

        assertEquals(List.of("[MiniGames] Snow Queen was sent to you."), plainMessages(a));
        ItemStack info = a.getInventory().getItem(0);
        assertEquals(Material.WRITTEN_BOOK, info.getType());
        assertEquals("Info: Snow Queen", book(info).getTitle());
        assertEquals("Minigame", book(info).getAuthor());
        assertEquals("Wakes first on a winter night.\nFreezes one player: they can´t vote the next day.\n"
                + "\"Cold hands, warm heart.\"", plain(page(info)));

        run(a, "game roleinfo Nobody");
        assertEquals(List.of("[MiniGames] Nobody does not exist."), plainMessages(a));
        run(m, "game roleinfo Q.T");
        assertEquals(List.of("[MiniGames] Q.T was sent to you."), plainMessages(m), "the manager may read them too");
    }

    /** A description's {@code §} colours show in the book, as 2.6.3's String pages showed them. */
    @Test
    void roleBookKeepsTheColoursOfTheDescription() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        gameWith("w1", m, a);
        assign(m, "The Black Wolf");

        run(m, "game start");

        Component text = page(a.getInventory().getItem(5));
        assertEquals("Dangerous: eats a villager each night.\nKnows the other wolves.", plain(text));
        assertEquals(NamedTextColor.RED, colourOf(text, "Dangerous:"));
        assertNull(colourOf(text, " eats a villager each night.\nKnows the other wolves."), "§r ends the colour");
    }

    /** The colour of the part of the component whose own text is exactly this. */
    private static net.kyori.adventure.text.format.TextColor colourOf(Component component, String text) {
        if (component instanceof net.kyori.adventure.text.TextComponent part && part.content().equals(text)) {
            return part.color();
        }
        for (Component child : component.children()) {
            if (plain(child).contains(text)) {
                return colourOf(child, text);
            }
        }
        throw new AssertionError("no part reads '" + text + "' in " + component);
    }

    @Test
    void werewolfConfigWith105RolesLoads() throws IOException {
        byte[] before = Files.readAllBytes(dataFolder().resolve("Werewolf").resolve("werewolfConfig.yml"));
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        WerewolfGame game = gameWith("w1", m, a);

        Set<String> names = game.getRoleNames();
        assertEquals(105, names.size());
        for (String name : List.of("Snow Queen", "The Yule Goat", "Ghosts of Winter", "Smith's Apprentice", "Q.T",
                "Village Fool", "Teeth of Winter")) {
            assertTrue(names.contains(name), name);
        }
        assertEquals(30, sortedRoles("Wolf").size());
        assertEquals(50, sortedRoles("Village").size());
        assertEquals(25, sortedRoles("Other").size());

        for (String category : List.of("Wolf", "Village", "Other")) {
            run(m, "game config");
            click(m, CATEGORY_SLOT.get(category), ClickType.LEFT);
            List<String> shown = new ArrayList<>();
            for (int slot = 0; slot < 45 && top(m).getItem(slot) != null; slot++) {
                shown.add(nameOf(top(m).getItem(slot)));
            }
            if (top(m).getItem(53) != null) {
                click(m, 53, ClickType.LEFT);
                for (int slot = 0; slot < 45 && top(m).getItem(slot) != null; slot++) {
                    shown.add(nameOf(top(m).getItem(slot)));
                }
            }
            assertEquals(sortedRoles(category), shown, category);
        }

        run(a, "game roleinfo Ghosts of Winter");
        assertEquals("Info: Ghosts of Winter", book(a.getInventory().getItem(0)).getTitle());
        run(m, "game end");
        assertTrue(java.util.Arrays.equals(before,
                Files.readAllBytes(dataFolder().resolve("Werewolf").resolve("werewolfConfig.yml"))),
                "nothing rewrites the roles file");
    }

    /** Fix 1.16 as Task 6 made it, pinned here: the join-time game mode is back after the end and after a leave. */
    @Test
    void adventureModeRestoredAfterEnd() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        b.setGameMode(GameMode.CREATIVE);
        b.setAllowFlight(true);
        b.setFlying(true);
        m.setGameMode(GameMode.CREATIVE);
        WerewolfGame game = gameWith("w1", m, a, b, c);
        for (RecordingPlayer p : List.of(a, b, c)) {
            assertEquals(GameMode.ADVENTURE, p.getGameMode(), p.getName());
        }
        assertEquals(GameMode.CREATIVE, m.getGameMode());

        run(c, "game leave");
        assertEquals(GameMode.SURVIVAL, c.getGameMode(), "a player who leaves gets their mode back at once");
        assertFalse(c.isSilent());
        run(m, "game end");

        assertEquals(GameMode.SURVIVAL, a.getGameMode());
        assertEquals(GameMode.CREATIVE, b.getGameMode());
        assertTrue(b.getAllowFlight());
        assertTrue(b.isFlying());
        assertEquals(GameMode.CREATIVE, m.getGameMode());
        for (RecordingPlayer p : List.of(m, a, b)) {
            assertFalse(p.isSilent(), p.getName());
            assertSame(server.getScoreboardManager().getMainScoreboard(), p.getScoreboard(), p.getName());
            assertFalse(game.getBossBar().getPlayers().contains(p), p.getName());
        }
        assertTrue(game.hasEnded());
    }

    @Test
    void leaveTakesThePlayerOut() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        WerewolfGame game = gameWith("w1", m, a, b);

        run(a, "game leave");

        assertFalse(game.isInGame(a.getUniqueId()));
        assertFalse(game.getBossBar().getPlayers().contains(a));
        assertSame(server.getScoreboardManager().getMainScoreboard(), a.getScoreboard());
        assertEquals(2, playerCount(game));
        plainMessages(b);
        run(b, "game list");
        assertEquals("[MiniGames] [1]: [B]", plainMessages(b).get(1));
    }

    // ------------------------------------------------------------ fix tests

    /**
     * Fix 1.15: the role screens are recognised by their holder, never by their title. 2.6.3 compared the view's
     * title with {@code !=} (WerewolfGame.java:421 at a962100). Through a view that builds the title anew, as Paper
     * 26.2 and MockBukkit do, no click was ever handled, so the manager could take the buttons out; and any chest
     * that carried the same title was taken for the screen.
     */
    @Test
    void inventoriesRecognisedByHolder() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        gameWith("w1", m, a);

        // another plugin's chest with the same title, even as the very same String, is not the game's screen
        Inventory foreign = server.createInventory(null, 54, "Configuration");
        foreign.setItem(22, named(Material.PAPER, "Village"));
        foreign.setItem(49, named(Material.PLAYER_HEAD, "Players without roles"));
        m.openInventory(foreign);
        InventoryClickEvent foreignClick = click(m, 22, ClickType.LEFT);
        assertFalse(foreignClick.isCancelled(), "another plugin's chest is left alone");
        assertSame(foreign, top(m), "and no role page opens");

        // the game's own screen, through MockBukkit's view, whose title is a new String as on Paper 26.2
        run(m, "game config");
        InventoryView real = m.getOpenInventory();
        assertNotSame(real.getTitle(), "Configuration");
        InventoryClickEvent own = new InventoryClickEvent(real, InventoryType.SlotType.CONTAINER, 22, ClickType.LEFT,
                InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(own);
        assertTrue(own.isCancelled(), "nothing is taken out of the screen");
        assertEquals(sortedRoles("Village").get(0), nameOf(top(m).getItem(0)), "the Village page opened");
    }

    /**
     * Fix 1.15, with R36: while a role screen is open no click or drag moves an item. 2.6.3 handled only clicks on an
     * item: a click on an empty slot of the screen put the cursor's item into it, where it was lost when the screen
     * closed, a drag did the same, and an item of the player's own that looked like a button acted as one.
     */
    @Test
    void screenClicksNeverMoveAnItem() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        gameWith("w1", m, a);
        m.getInventory().setItem(0, named(Material.PAPER, "Village"));
        run(m, "game config");

        m.setItemOnCursor(new ItemStack(Material.DIAMOND));
        InventoryClickEvent intoEmpty = click(m, 0, ClickType.LEFT);
        assertTrue(intoEmpty.isCancelled(), "nothing is put into the screen");

        InventoryClickEvent ownPaper = click(m, 54, ClickType.LEFT);      // the first slot of the player's own inventory
        assertTrue(ownPaper.isCancelled());
        assertEquals("Wolf", nameOf(top(m).getItem(20)), "the player's own paper is no button");

        InventoryDragEvent drag = new InventoryDragEvent(screen(m), null, new ItemStack(Material.DIAMOND), false,
                Map.of(0, new ItemStack(Material.DIAMOND), 1, new ItemStack(Material.DIAMOND)));
        server.getPluginManager().callEvent(drag);
        assertTrue(drag.isCancelled(), "nothing is dragged into the screen");
    }

    /** Fix 1.15: the end closes a role screen still open, so no item can be taken out of a dead game's screen. */
    @Test
    void endClosesTheRoleScreen() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        gameWith("w1", m, a);
        run(m, "game config");
        assertEquals(InventoryType.CHEST, m.getOpenInventory().getType());

        run(m, "game end");

        assertEquals(InventoryType.CRAFTING, m.getOpenInventory().getType(), "the screen is closed");
    }

    /**
     * Fix 1.18, reachable: 2.6.3's head counter is not lowered by an elimination, so after one the confirm check
     * ({@code heads >= 0}, WerewolfGame.java:464) passed with more roles than living players, and the assignment
     * (:193-211) looped for ever on the main thread. Now the confirm refuses, nothing is assigned, and the screen
     * stays open so the manager can remove a role.
     */
    @Test
    void moreRolesThanPlayersRefusesToStart() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        gameWith("w1", m, a, b);
        addRole(m, "Seer");
        addRole(m, "Alpha Wolf");
        assertEquals(Material.SKELETON_SKULL, top(m).getItem(49).getType(), "two roles for two players");
        run(m, "game eliminate A");
        run(m, "game config");
        plainMessages(m);

        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> confirm(m), "2.6.3 never came back from here");

        List<String> said = plainMessages(m);
        assertTrue(said.contains("[MiniGames] No role was given: there are 2 roles for 1 player still alive. "
                + "Remove 1 role and confirm again."), said.toString());
        assertFalse(said.contains(ASSIGNED), said.toString());
        assertEquals(InventoryType.CHEST, m.getOpenInventory().getType(), "the screen stays open");
        assertEquals(Material.SKELETON_SKULL, top(m).getItem(49).getType(), "fewer players than roles");
        plainMessages(b);
        plainMessages(m);
        run(m, "game start");
        assertEquals(List.of(NO_ROLES_YET), plainMessages(m), "spec 1.18: the game refuses to start");
        assertEquals(List.of(), plainMessages(b), "nobody was given a role, and the game did not start");
        assertNull(b.getInventory().getItem(5));
        assertEquals("Game starting", plain(board(game("w1")).getObjective(DisplaySlot.SIDEBAR).displayName()));

        // one role fewer, and the confirm goes through
        openPageOf(m, "Seer");
        click(m, slotNamed(m, "Seer"), ClickType.RIGHT);
        plainMessages(m);
        confirm(m);
        assertEquals(List.of(ASSIGNED), plainMessages(m));
        run(m, "game start");
        assertEquals("Alpha Wolf", roleIn(plainMessages(b)));
        assertEquals(List.of("[MiniGames] The game was started."), plainMessages(m));
    }

    /**
     * Spec 1.18: the game refuses to start unless the roles were confirmed for the players alive now. 2.6.3 started
     * with the roles of an earlier confirm, so a player eliminated since was handed a role too, and a role could be
     * held twice.
     */
    @Test
    void startAfterAnEliminationNeedsANewConfirm() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        RecordingPlayer c = member("C", 0, 0);
        WerewolfGame game = gameWith("w1", m, a, b, c);
        assign(m, "Seer", "Alpha Wolf", "Baker");
        run(m, "game eliminate A");
        for (RecordingPlayer p : List.of(m, a, b, c)) {
            plainMessages(p);
        }

        run(m, "game start");

        assertEquals(List.of(LIVING_CHANGED), plainMessages(m));
        for (RecordingPlayer p : List.of(a, b, c)) {
            assertEquals(List.of(), plainMessages(p), p.getName() + " gets no role and no start");
            assertNull(p.getInventory().getItem(5), p.getName());
        }
        assertEquals("Game starting", plain(board(game).getObjective(DisplaySlot.SIDEBAR).displayName()));

        // a confirm for the two players alive now
        openPageOf(m, "Baker");
        click(m, slotNamed(m, "Baker"), ClickType.RIGHT);
        confirm(m);
        plainMessages(m);
        run(m, "game start");

        assertEquals(List.of("[MiniGames] The game was started."), plainMessages(m));
        String bRole = roleIn(plainMessages(b));
        String cRole = roleIn(plainMessages(c));
        assertEquals(Set.of("Seer", "Alpha Wolf"), new HashSet<>(java.util.Arrays.asList(bRole, cRole)));
        assertNull(roleIn(plainMessages(a)), "the dead player is handed no role of the earlier confirm");
        assertNull(a.getInventory().getItem(5));

        // a revive changes the living players again
        run(m, "game revive A");
        plainMessages(m);
        run(m, "game start");
        assertEquals(List.of(LIVING_CHANGED), plainMessages(m));
    }

    /**
     * Fix 1.18 through R23: {@code /game revive} after a disconnect (the command's own usage text) ran addPlayer
     * again, which raised the head counter and listed the player twice among the living, so the screen offered a role
     * too many and the assignment looped for ever.
     */
    @Test
    void reviveAfterADisconnectNeverHangsTheRoleAssignment() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        gameWith("w1", m, a, b);
        addRole(m, "Seer");
        addRole(m, "Alpha Wolf");
        a.disconnect();
        server.addPlayer(a);
        run(m, "game revive A");
        addRole(m, "Baker");
        plainMessages(m);

        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> confirm(m), "2.6.3 never came back from here");

        List<String> said = plainMessages(m);
        assertFalse(said.contains(ASSIGNED), said.toString());
        assertTrue(said.contains(TOO_MANY), "three roles for two players: " + said);
    }

    /**
     * Fix 1.16 with R22 and R36: the skull and the books are marked as handed out, so the snapshot takes them back,
     * and what they replaced is given back. 2.6.3 wrote the skull over the player's helmet and the books over hotbar
     * slots 5 and 6, and left all three behind after the end.
     */
    @Test
    void skullHelmetAndBooksRemovedAfterEnd() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        a.getInventory().setHelmet(named(Material.DIAMOND_HELMET, "A's helmet"));
        a.getInventory().setItem(5, named(Material.IRON_SWORD, "Sword"));
        ItemStack wands = named(Material.STICK, "Wand");
        wands.setAmount(3);
        a.getInventory().setItem(6, wands);
        WerewolfGame game = gameWith("w1", m, a, b);
        assign(m, "Seer", "Alpha Wolf");
        run(m, "game start");
        run(a, "game roleinfo Snow Queen");
        run(m, "game eliminate A");
        run(m, "game eliminate B");
        assertEquals(Material.SKELETON_SKULL, a.getInventory().getHelmet().getType());
        assertEquals(Material.WRITTEN_BOOK, a.getInventory().getItem(5).getType());
        assertEquals(Material.WRITABLE_BOOK, a.getInventory().getItem(6).getType());

        run(m, "game end");

        PlayerInventory inventory = a.getInventory();
        assertEquals("A's helmet", nameOf(inventory.getHelmet()));
        assertEquals(1, count(inventory, Material.DIAMOND_HELMET), "the helmet is back once");
        assertEquals("Sword", nameOf(inventory.getItem(5)));
        assertEquals(1, count(inventory, Material.IRON_SWORD));
        assertEquals("Wand", nameOf(inventory.getItem(6)));
        assertEquals(3, inventory.getItem(6).getAmount());
        assertEquals(3, count(inventory, Material.STICK));
        assertNothingHandedOutLeft(a);
        assertNothingHandedOutLeft(b);
        assertNull(b.getInventory().getHelmet());
        assertNull(b.getInventory().getItem(5));
        assertNull(b.getInventory().getItem(6));
        assertTrue(game.hasEnded());
    }

    /**
     * R36: a helmet put on after joining, which the snapshot never saw, is not lost under the skull. R51: it comes
     * back on the head, as it was when the skull took its place; the earlier snapshot moved it into the inventory to
     * put the join-time bare head back.
     */
    @Test
    void helmetPutOnAfterJoiningIsNotLost() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        gameWith("w1", m, a);
        a.getInventory().setHelmet(named(Material.GOLDEN_HELMET, "Cap"));

        run(m, "game eliminate A");
        assertEquals(Material.SKELETON_SKULL, a.getInventory().getHelmet().getType());
        run(a, "game leave");

        PlayerInventory inventory = a.getInventory();
        assertEquals("Cap", nameOf(inventory.getHelmet()), "the Cap the skull replaced is back on the head");
        assertEquals(1, count(inventory, Material.GOLDEN_HELMET));
        assertNothingHandedOutLeft(a);
    }

    /**
     * R51: Werewolf takes only the helmet under the skull. A player who stores the helmet and chestplate they joined
     * in before the game starts, and then dies, gets neither back a second time, and the skull goes.
     */
    @Test
    void armourStoredBeforeTheStartIsNotDoubled() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        a.getInventory().setHelmet(named(Material.DIAMOND_HELMET, "A's helmet"));
        a.getInventory().setChestplate(named(Material.IRON_CHESTPLATE, "A's chestplate"));
        gameWith("w1", m, a, b);
        a.getInventory().setArmorContents(new ItemStack[4]);   // into a chest, before the start
        assign(m, "Seer", "Alpha Wolf");
        run(m, "game start");
        run(m, "game eliminate A");

        run(m, "game end");

        PlayerInventory inventory = a.getInventory();
        assertEquals(0, count(inventory, Material.DIAMOND_HELMET), "no second helmet");
        assertEquals(0, count(inventory, Material.IRON_CHESTPLATE), "no second chestplate");
        assertNull(inventory.getHelmet());
        assertNothingHandedOutLeft(a);
    }

    /**
     * R51: a player who swaps their helmet during the game, the first one going into a chest, and then dies gets the
     * helmet the skull took back on the head once, and not the one they joined in.
     */
    @Test
    void aHelmetSwappedDuringTheGameComesBackAsTakenOnce() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        a.getInventory().setHelmet(named(Material.IRON_HELMET, "Lid"));
        a.getInventory().setLeggings(named(Material.GOLDEN_LEGGINGS, "Legs"));
        gameWith("w1", m, a);
        a.getInventory().setHelmet(named(Material.GOLDEN_HELMET, "Cap"));   // the Lid into a chest
        a.getInventory().setLeggings(null);                                  // the leggings too
        run(m, "game eliminate A");

        run(m, "game end");

        PlayerInventory inventory = a.getInventory();
        assertEquals("Cap", nameOf(inventory.getHelmet()));
        assertEquals(1, count(inventory, Material.GOLDEN_HELMET));
        assertEquals(0, count(inventory, Material.IRON_HELMET), "the Lid stays in the chest");
        assertEquals(0, count(inventory, Material.GOLDEN_LEGGINGS), "the leggings too");
        assertNothingHandedOutLeft(a);
    }

    /**
     * R36 and the quit give-back (Task 19's I2): a player offline when the game ends is never taken out by it, so
     * what Werewolf holds for them goes back when they quit, while they are still there. Here the Cap under the
     * skull of an eliminated player who logs off; the game ends while they are away.
     */
    @Test
    void quittingEliminatedPlayerKeepsTheirHelmet() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        gameWith("w1", m, a);
        a.getInventory().setHelmet(named(Material.GOLDEN_HELMET, "Cap"));
        run(m, "game eliminate A");

        a.disconnect();
        assertEquals("Cap", nameOf(a.getInventory().getHelmet()), "given back while A is still there");
        run(m, "game end");
        server.addPlayer(a);

        PlayerInventory inventory = a.getInventory();
        assertTrue(inventory.containsAtLeast(named(Material.GOLDEN_HELMET, "Cap"), 1));
        assertEquals(1, count(inventory, Material.GOLDEN_HELMET), "neither lost nor doubled");
        assertNothingHandedOutLeft(a);
        assertEquals(GameMode.SURVIVAL, a.getGameMode());
    }

    /**
     * Today's quit and rejoin rule, kept (fix 1.14): a dead player who logs off and comes back during the game is
     * still dead, and wears the skull again, as the skull stayed on their head through a relog in 2.6.3.
     */
    @Test
    void rejoiningEliminatedPlayerWearsTheSkullAgain() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        gameWith("w1", m, a);
        a.getInventory().setHelmet(named(Material.GOLDEN_HELMET, "Cap"));
        run(m, "game eliminate A");
        a.disconnect();

        server.addPlayer(a);

        assertEquals(Material.SKELETON_SKULL, a.getInventory().getHelmet().getType(), "still dead");
        assertNotNull(a.getPotionEffect(PotionEffectType.INVISIBILITY));
        run(m, "game end");
        assertEquals(1, count(a.getInventory(), Material.GOLDEN_HELMET), "the Cap is kept once");
        assertNothingHandedOutLeft(a);
    }

    /**
     * R36 and the quit give-back: the items the books replaced in slots 5 and 6 go back when the player quits. The
     * books move aside and stay, so a will written in the game survives the relog.
     */
    @Test
    void quittingPlayerKeepsTheirSlotItemsAndTheirBooks() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        for (RecordingPlayer p : List.of(a, b)) {
            p.getInventory().setItem(5, named(Material.IRON_SWORD, p.getName() + "'s sword"));
            p.getInventory().setItem(6, named(Material.STICK, p.getName() + "'s wand"));
        }
        gameWith("w1", m, a, b);
        assign(m, "Seer", "Alpha Wolf");
        run(m, "game start");
        ItemStack will = a.getInventory().getItem(6);
        BookMeta written = (BookMeta) will.getItemMeta();
        written.addPage("My last will");
        will.setItemMeta(written);
        a.getInventory().setItem(6, will);

        a.disconnect();
        b.disconnect();

        assertEquals("A's sword", nameOf(a.getInventory().getItem(5)), "given back while A is still there");
        assertEquals("A's wand", nameOf(a.getInventory().getItem(6)));
        assertEquals(1, count(a.getInventory(), Material.WRITTEN_BOOK), "the role book moved aside");
        assertEquals(1, count(a.getInventory(), Material.WRITABLE_BOOK), "so did the will");

        // A comes back during the game and still has the books; B comes back after it
        server.addPlayer(a);
        assertEquals(1, count(a.getInventory(), Material.WRITTEN_BOOK));
        for (ItemStack item : a.getInventory().getContents()) {
            if (item != null && item.getType() == Material.WRITABLE_BOOK) {
                assertEquals("My last will", book(item).getPage(1), "the will survives the relog");
            }
        }
        run(m, "game end");
        server.addPlayer(b);

        for (RecordingPlayer p : List.of(a, b)) {
            PlayerInventory inventory = p.getInventory();
            assertEquals(p.getName() + "'s sword", nameOf(inventory.getItem(5)), p.getName());
            assertEquals(p.getName() + "'s wand", nameOf(inventory.getItem(6)), p.getName());
            assertEquals(1, count(inventory, Material.IRON_SWORD), p.getName());
            assertEquals(1, count(inventory, Material.STICK), p.getName());
            assertNothingHandedOutLeft(p);
        }
    }

    /** Fix 1.16 with R22: a player who left before the start gets no role book; a marked book would never go back. */
    @Test
    void aPlayerWhoLeftGetsNoBook() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        b.getInventory().setItem(5, named(Material.IRON_SWORD, "Sword"));
        gameWith("w1", m, a, b);
        assign(m, "Seer");
        run(b, "game leave");
        plainMessages(b);
        plainMessages(m);

        run(m, "game start");
        assertEquals(List.of(LIVING_CHANGED), plainMessages(m), "the living players changed");
        run(m, "game config");
        confirm(m);
        plainMessages(a);
        run(m, "game start");

        assertEquals("Seer", roleIn(plainMessages(a)));
        assertNull(roleIn(plainMessages(b)));
        assertEquals("Sword", nameOf(b.getInventory().getItem(5)));
        assertEquals(0, count(b.getInventory(), Material.WRITTEN_BOOK));
    }

    /**
     * Fix 1.14: a player away at the start gets the books when they come back. 2.6.3 gave them to the Player object
     * of before the relog, so the player who came back had none.
     */
    @Test
    void playerAwayAtTheStartGetsTheBooksOnRejoin() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        gameWith("w1", m, a, b);
        assign(m, "Seer", "Alpha Wolf");
        a.disconnect();

        run(m, "game start");
        RecordingPlayer back = rejoinAsNew(a);

        List<String> said = plainMessages(back);
        String role = roleIn(said);
        assertNotNull(role, "no role message: " + said);
        assertTrue(Set.of("Seer", "Alpha Wolf").contains(role), said.toString());
        assertEquals(role, book(back.getInventory().getItem(5)).getTitle());
        assertEquals("Will", nameOf(back.getInventory().getItem(6)));
    }

    /**
     * Fix 1.14: the manager's role list names the players. 2.6.3 printed its map of Player objects, so the list
     * read as Java object names.
     */
    @Test
    void assignedRolesListedByName() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        gameWith("w1", m, a, b);
        assign(m, "Seer", "Alpha Wolf");
        plainMessages(m);
        plainMessages(a);

        run(m, "game list");

        List<String> said = plainMessages(m);
        assertEquals(6, said.size(), said.toString());
        assertEquals("[MiniGames] Assigned Roles:", said.get(4));
        assertTrue(said.get(5).equals("[MiniGames] {A=Seer, B=Alpha Wolf}")
                || said.get(5).equals("[MiniGames] {A=Alpha Wolf, B=Seer}"), said.get(5));
        run(a, "game list");
        assertEquals(4, plainMessages(a).size(), "only the manager sees the roles");
    }

    /**
     * R46 (a) with fix 2.1: a player is in at most one game. 2.6.3's {@code /game revive} added any online player,
     * so a player of another game ended up in both, and the Werewolf game changed their game mode and teleported
     * them away from the other game.
     */
    @Test
    void reviveRefusesAPlayerInAnotherGame() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer m2 = member("M2", 100, 100);
        RecordingPlayer b = member("B", 100, 100);
        WerewolfGame game = gameWith("w1", m, a);
        run(m2, "game create hide g2");
        run(b, "game join g2");
        AbstractGame other = plugin.games().byName("g2").orElseThrow();
        assertTrue(other.isInGame(b.getUniqueId()));
        plainMessages(m);

        run(m, "game revive B");

        assertEquals(List.of("[MiniGames] B is already part of a mini game."), plainMessages(m));
        assertFalse(game.isInGame(b.getUniqueId()), "B is not added to the Werewolf game");
        assertTrue(other.isInGame(b.getUniqueId()), "B stays in the game they are in");
        assertEquals(2, playerCount(game));
        assertFalse(game.getBossBar().getPlayers().contains(b));
        assertEquals(0.0, b.getLocation().distance(at(100, 100)), 0.01, "B is not teleported to the Werewolf warp");
        assertFalse(b.isSilent());

        run(m2, "game end");
        assertEquals(GameMode.SURVIVAL, b.getGameMode(), "the other game puts B back as usual");
    }

    /**
     * Fix 2.1 with the review's I1: {@code /game revive} refuses the manager of another game, as {@code /game join}
     * does. A quiz manager isn't one of its players until {@code /game ready}, so the player check alone let them into
     * the Werewolf game, where they were sent to its warp and put in adventure mode.
     */
    @Test
    void reviveRefusesAManagerOfAnotherGame() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer m2 = member("M2", 100, 100);
        WerewolfGame game = gameWith("w1", m, a);
        run(m2, "game create quiz q2");
        assertFalse(plugin.games().byName("q2").orElseThrow().isInGame(m2.getUniqueId()), "not a player yet");
        plainMessages(m);

        run(m, "game revive M2");

        assertEquals(List.of("[MiniGames] M2 is already the manager of an other game."), plainMessages(m));
        assertFalse(game.isInGame(m2.getUniqueId()));
        assertEquals(GameMode.SURVIVAL, m2.getGameMode());
        assertEquals(0.0, m2.getLocation().distance(at(100, 100)), 0.01, "M2 stays where their game is");
        assertEquals(2, playerCount(game));

        // the Werewolf game's own manager may still be revived into it
        run(m, "game leave");
        assertFalse(game.isInGame(m.getUniqueId()));
        run(m, "game revive M");
        assertTrue(game.isInGame(m.getUniqueId()));
    }

    /**
     * Fix 2.1 with the review's I1: {@code /game revive} stops a spectator spectating before adding them, as
     * {@code /game join} does, whichever game they watch.
     */
    @Test
    void reviveStopsSpectatingFirst() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer m2 = member("M2", 100, 100);
        RecordingPlayer c = member("C", 0, 0);
        RecordingPlayer d = member("D", 0, 0);
        WerewolfGame game = gameWith("w1", m, a);
        run(m2, "game create hide g2");
        AbstractGame other = plugin.games().byName("g2").orElseThrow();
        run(c, "game spectate g2");
        run(d, "game spectate w1");
        assertTrue(other.isSpectating(c.getUniqueId()));
        assertTrue(game.isSpectating(d.getUniqueId()));
        plainMessages(c);
        plainMessages(d);

        run(m, "game revive C");
        run(m, "game revive D");

        assertFalse(other.isSpectating(c.getUniqueId()), "C no longer watches the other game");
        assertFalse(game.isSpectating(d.getUniqueId()), "D no longer watches this game");
        for (RecordingPlayer p : List.of(c, d)) {
            assertTrue(game.isInGame(p.getUniqueId()), p.getName());
            assertTrue(plainMessages(p).contains("[MiniGames] You stopped spectating."), p.getName());
            assertSame(board(game), p.getScoreboard(), p.getName() + " is on the game's board");
        }
    }

    /**
     * R23: {@code /game revive} lists a player once. 2.6.3 ran addPlayer again: the player was listed twice, the
     * player count doubled, and after one {@code /game leave} the player was still in the game.
     */
    @Test
    void reviveDoesNotListAPlayerTwice() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        WerewolfGame game = gameWith("w1", m, a, b);
        assertEquals(3, playerCount(game));
        run(m, "game eliminate A");
        plainMessages(m);

        run(m, "game revive A");

        assertEquals(List.of("[MiniGames] You revived A."), plainMessages(m));
        assertEquals(1, Collections.frequency(game.getPlayers(), a.getUniqueId()));
        assertEquals(3, playerCount(game));
        // B, alive, is revived after a disconnect, as the command's usage text has it
        b.disconnect();
        server.addPlayer(b);
        run(m, "game revive B");
        assertEquals(1, Collections.frequency(game.getPlayers(), b.getUniqueId()));
        assertEquals(3, playerCount(game));
        plainMessages(m);
        run(m, "game list");
        assertEquals("[MiniGames] [2]: [B, A]", plainMessages(m).get(1), "each is alive once, A again last");

        run(a, "game leave");
        assertFalse(game.isInGame(a.getUniqueId()), "one leave takes A out");
        assertFalse(plugin.games().gameOf(a.getUniqueId()).isPresent());
        assertEquals(GameMode.SURVIVAL, a.getGameMode());
        assertFalse(a.isSilent());

        run(m, "game end");
        assertFalse(game.isInGame(b.getUniqueId()));
        assertEquals(GameMode.SURVIVAL, b.getGameMode(), "the revived B is restored at the end");
        assertFalse(b.isSilent());
        assertNothingHandedOutLeft(b);
    }

    /**
     * R23 with the survey's Revive bug (games.md §3.6): a revived player is alive again, so the marks of death come
     * off. 2.6.3 left the skull and the invisibility on a player it had brought back.
     */
    @Test
    void revivedPlayerIsAliveAgain() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        gameWith("w1", m, a, b);
        a.getInventory().setHelmet(named(Material.GOLDEN_HELMET, "Cap"));
        run(m, "game eliminate A");
        a.setLocation(at(40, 40));

        run(m, "game revive A");

        assertEquals("Cap", nameOf(a.getInventory().getHelmet()), "the skull comes off");
        assertEquals(1, count(a.getInventory(), Material.GOLDEN_HELMET));
        assertEquals(0, count(a.getInventory(), Material.SKELETON_SKULL));
        assertNull(a.getPotionEffect(PotionEffectType.INVISIBILITY));
        assertTrue(a.isSilent());
        assertEquals(0.0, a.getLocation().distance(at(0, 0)), 0.01, "back at the warp, as 2.6.3 did");
        plainMessages(a);
        run(a, "game vote B");
        assertEquals(List.of("[MiniGames] B was suggested by A"), plainMessages(a));
    }

    /**
     * Fix 1.15: the Switchables screen of a Werewolf game is the game's own inventory too, so it is recognised. 2.6.3's
     * Werewolf replaced the click handler, so a click there changed no switch, not even Werewolf's own throwable
     * switch, and the books could be taken out.
     */
    @Test
    void switchablesWorkInAWerewolfGame() {
        RecordingPlayer m = member("M", 0, 0);
        WerewolfGame game = gameWith("w1", m);
        game.openGUI_Switchables(m);
        InventoryView view = m.getOpenInventory();
        int slot = -1;
        for (int i = 0; i < view.getTopInventory().getSize(); i++) {
            if ("throwable".equals(nameOf(view.getTopInventory().getItem(i)))) {
                slot = i;
            }
        }
        assertTrue(slot >= 0);
        assertTrue(game.getThrowable());

        InventoryClickEvent event = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, slot,
                ClickType.LEFT, InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(event);

        assertTrue(event.isCancelled());
        assertFalse(game.getThrowable());
    }

    /**
     * Fixes 1.5 and 1.16, with R45: a server stop puts the players back as {@code /game end} does, closes the role
     * screen and schedules nothing. Werewolf records no result of any kind, so there is nothing for a stop to skip.
     */
    @Test
    void serverStopPutsThePlayersBack() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        a.getInventory().setHelmet(named(Material.DIAMOND_HELMET, "A's helmet"));
        a.getInventory().setItem(5, named(Material.IRON_SWORD, "Sword"));
        WerewolfGame game = gameWith("w1", m, a, b);
        assign(m, "Seer", "Alpha Wolf");
        run(m, "game start");
        run(m, "game eliminate A");
        run(m, "game config");
        int before = nextTaskId();

        plugin.endAllGamesForShutdown();

        assertEquals(before + 1, nextTaskId(), "nothing is scheduled");
        assertTrue(game.hasEnded());
        assertEquals(InventoryType.CRAFTING, m.getOpenInventory().getType(), "the role screen is closed");
        assertEquals("A's helmet", nameOf(a.getInventory().getHelmet()));
        assertEquals("Sword", nameOf(a.getInventory().getItem(5)));
        for (RecordingPlayer p : List.of(m, a, b)) {
            assertNothingHandedOutLeft(p);
            assertEquals(GameMode.SURVIVAL, p.getGameMode(), p.getName());
            assertFalse(p.isSilent(), p.getName());
        }
    }

    /**
     * R35 (r, g): a player who is offline when the manager kicks them is taken out all the same, through the
     * online-is-null branch of removePlayer: off the player and the living lists, their snapshot owed. What the
     * game held for them went back when they quit. At their next join they get their own state back, and are shown on
     * Dynmap again: the game hid them there, showing needs an online player, and Dynmap keeps its list across
     * restarts.
     */
    @Test
    void anOfflinePlayerKickedIsTakenOutAndShownOnTheMapAtRejoin() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        RecordingPlayer b = member("B", 0, 0);
        a.getInventory().setHelmet(named(Material.GOLDEN_HELMET, "Cap"));
        WerewolfGame game = gameWith("w1", m, a, b);
        MapLog map = MapLog.watch(game);
        run(m, "game eliminate A");
        a.disconnect();
        plainMessages(m);

        run(m, "game kick A");

        assertTrue(plainMessages(m).contains("[MiniGames] You kicked A from game."));
        assertFalse(game.isInGame(a.getUniqueId()));
        assertEquals(List.of(m.getUniqueId(), b.getUniqueId()), game.getPlayers());
        plainMessages(b);
        run(b, "game list");
        assertEquals("[MiniGames] [1]: [B]", plainMessages(b).get(1), "A is off the living list");
        assertFalse(map.shown.contains("A"), "nobody to show while A is away");

        server.addPlayer(a);

        assertTrue(map.shown.contains("A"), "shown on Dynmap again");
        assertEquals(GameMode.SURVIVAL, a.getGameMode());
        assertNull(a.getPotionEffect(PotionEffectType.INVISIBILITY));
        assertEquals("Cap", nameOf(a.getInventory().getHelmet()));
        assertEquals(1, count(a.getInventory(), Material.GOLDEN_HELMET));
        assertNothingHandedOutLeft(a);
    }

    /** R35 (g): the same for a player who is away when the game ends. */
    @Test
    void aPlayerAwayAtTheEndIsShownOnTheMapAtRejoin() {
        RecordingPlayer m = member("M", 0, 0);
        RecordingPlayer a = member("A", 0, 0);
        WerewolfGame game = gameWith("w1", m, a);
        MapLog map = MapLog.watch(game);
        a.disconnect();

        run(m, "game end");
        assertFalse(map.shown.contains("A"));
        server.addPlayer(a);

        assertTrue(map.shown.contains("A"));
        assertEquals(GameMode.SURVIVAL, a.getGameMode());
    }
}
