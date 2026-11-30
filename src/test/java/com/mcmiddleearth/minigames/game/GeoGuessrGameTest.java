package com.mcmiddleearth.minigames.game;

import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.input.DialogPort;
import com.mcmiddleearth.minigames.input.DialogResponse;
import com.mcmiddleearth.minigames.input.DialogView;
import com.mcmiddleearth.minigames.input.FakeDialogPort;
import com.mcmiddleearth.minigames.scoreboard.GeoGuessrGameScoreboard;
import com.mcmiddleearth.minigames.testutil.LegacyReaders;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import com.mcmiddleearth.minigames.testutil.PaperChat;
import com.mcmiddleearth.minigames.testutil.RecordingPlayer;
import com.mcmiddleearth.minigames.testutil.TestClickCallbackProvider;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Objective;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GeoGuessr rounds with a [Guess] button and a guess dialog (Task 18). The expected texts are 2.6.3's, as recorded in
 * the survey (input-and-data.md §1.3, §3.4) and checked on the pre-move conversation code by a probe before the move.
 * Tests named after an approved change (spec §5.2, §5.4, fix 1.11) failed on that code.
 */
class GeoGuessrGameTest extends MiniGamesTest {

    private static final String SECTION = String.valueOf((char) 167);
    private static final String HELMS_DEEP = "Helm's Deep";

    @TempDir
    Path warps;

    private FakeDialogPort dialogs;
    private World world;
    private RecordingPlayer host;
    private RecordingPlayer p1;
    private RecordingPlayer p2;
    private GeoGuessrGame game;
    /** The names of the warps by their x, to tell which warp a round went to (the pick is random). */
    private final Map<Integer, String> warpByX = new HashMap<>();
    /** Every chat line a player got, in order, with its click events; drained by {@link #lines}. */
    private final Map<Player, List<Component>> received = new HashMap<>();

    @BeforeEach
    void geo() throws IOException {
        dialogs = new FakeDialogPort();
        plugin.setDialogPortForTests(dialogs);
        world = server.getWorld("world");
        host = member("Host");
        plugin.getConfig().set("geoguessr.warps-folder", warps.toAbsolutePath().toString());
        Files.createDirectories(PluginData.getGeoGuessrDir().toPath());
        Files.writeString(PluginData.getGeoGuessrDir().toPath().resolve("areas.yml"),
                "a:\n  name: all\n  x1: 0\n  z1: 0\n  x2: 0\n  z2: 0\n");
        warp("helms", HELMS_DEEP, 1000, 70, 1000);
    }

    // ---------------------------------------------------------------- helpers

    private RecordingPlayer member(String name) {
        RecordingPlayer p = new RecordingPlayer(server, name, UUID.randomUUID());
        server.addPlayer(p);
        world = server.getWorld("world");
        p.setLocation(world.getSpawnLocation());
        p.setOp(true);
        return p;
    }

    private void warp(String file, String name, int x, int y, int z) throws IOException {
        warpByX.put(x, name);
        Files.writeString(warps.resolve(file + ".yml"), "name: \"" + name + "\"\ntype: PUBLIC"
                + "\nlocation:\n  world: world\n  x: " + x + ".0\n  y: " + y + ".0\n  z: " + z + ".0"
                + "\n  yaw: 0.0\n  pitch: 0.0\n");
    }

    /**
     * Waits for the game's async warp read and runs the tick of its hop back to the main thread (R35 j: a wait on
     * the result, not a number of ticks with a sleep each).
     */
    private void settle(GeoGuessrGame g) throws Exception {
        try {
            g.warpRead().get(10, java.util.concurrent.TimeUnit.SECONDS);
        } catch (java.util.concurrent.ExecutionException readFailed) {
            // the game logs it in the hop
        }
        server.getScheduler().performOneTick();
        assertFalse(g.isLoadingWarps(), "the read is back on the main thread");
    }

    /** Creates g1, readies it (the warp read is async), and lets P1 and P2 join. The host plays too. */
    private void start() throws Exception {
        run(host, "game create geo g1");
        game = (GeoGuessrGame) PluginData.getGame("g1");
        assertNotNull(game);
        run(host, "game ready");
        settle(game);
        assertTrue(game.isAnnounced());
        p1 = member("P1");
        p2 = member("P2");
        run(p1, "game join g1");
        run(p2, "game join g1");
        lines(host);
        lines(p1);
        lines(p2);
    }

    private void round() {
        run(host, "game round 5 30");
        server.getScheduler().performOneTick();
    }

    /** Another GeoGuessr game on the same server, readied by its own host in the area given ("a" = all). */
    private GeoGuessrGame otherGame(String name, RecordingPlayer manager, String area, RecordingPlayer... players)
            throws Exception {
        run(manager, "game create geo " + name);
        GeoGuessrGame other = (GeoGuessrGame) PluginData.getGame(name);
        assertNotNull(other);
        if (!area.equals("a")) {
            run(manager, "game setarea " + area);
        }
        run(manager, "game ready");
        settle(other);
        assertTrue(other.isAnnounced());
        for (RecordingPlayer p : players) {
            run(p, "game join " + name);
        }
        lines(manager);
        for (RecordingPlayer p : players) {
            lines(p);
        }
        return other;
    }

    /** areas.yml with "b" around Helm's Deep (1000, 1000) and "c" around Bree (2000, 2000). */
    private void westAndEastAreas() throws IOException {
        Files.writeString(PluginData.getGeoGuessrDir().toPath().resolve("areas.yml"),
                "a:\n  name: all\n  x1: 0\n  z1: 0\n  x2: 0\n  z2: 0\n"
                + "b:\n  name: west\n  x1: 0\n  z1: 0\n  x2: 1500\n  z2: 1500\n"
                + "c:\n  name: east\n  x1: 1500\n  z1: 1500\n  x2: 2500\n  z2: 2500\n");
    }

    /** One restoreGeo.yml entry, in 2.6.3's layout. */
    private static String entry(int index, double x, double y, double z, String line0) {
        return "'" + index + "':\n  x: " + x + "\n  y: " + y + "\n  z: " + z + "\n  '0': " + line0
                + "\n  '1': ''\n  '2': ''\n  '3': ''\n";
    }

    /** The name of the warp the round that is out went to. */
    private String warpName() {
        return warpByX.get(game.getWarp().getBlockX());
    }

    /** Drains the player's chat and keeps the components, so a later click can find a button. */
    private List<String> lines(Player p) {
        List<String> out = new ArrayList<>();
        Component c;
        while ((c = ((RecordingPlayer) p).nextComponentMessage()) != null) {
            received.computeIfAbsent(p, k -> new ArrayList<>()).add(c);
            out.add(plain(c));
        }
        return out;
    }

    private static String plain(Component c) {
        return PlainTextComponentSerializer.plainText().serialize(c);
    }

    /** The click event of the last [Guess] button the player got in chat. */
    private ClickEvent<?> lastGuessButton(Player p) {
        lines(p);
        List<Component> all = received.getOrDefault(p, List.of());
        for (int i = all.size() - 1; i >= 0; i--) {
            ClickEvent<?> event = buttonIn(all.get(i), "[Guess]");
            if (event != null) {
                return event;
            }
        }
        throw new AssertionError("no [Guess] button in " + all.stream().map(GeoGuessrGameTest::plain).toList());
    }

    private void clickGuess(Player p) {
        assertTrue(TestClickCallbackProvider.click(lastGuessButton(p), p));
    }

    private static ClickEvent<?> buttonIn(Component c, String label) {
        if (c.clickEvent() != null && plain(c).equals(label)) {
            return c.clickEvent();
        }
        for (Component child : c.children()) {
            ClickEvent<?> found = buttonIn(child, label);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static DialogResponse typed(String text) {
        return new DialogResponse("submit", Map.of("answer", text), false);
    }

    private void submit(Player p, String text) {
        dialogs.respond(p, typed(text));
    }

    /** [Guess], then Submit with the text. */
    private void guess(Player p, String text) {
        clickGuess(p);
        submit(p, text);
    }

    private DialogView.Text text(Player p) {
        return assertInstanceOf(DialogView.Text.class, dialogs.last(p));
    }

    private long shownTo(Player p) {
        return dialogs.shown().stream().filter(s -> s.player().equals(p.getUniqueId())).count();
    }

    private int score(Player p) {
        return ((GeoGuessrGameScoreboard) game.getBoard()).getScore(p.getName());
    }

    private int geoWins(Player p) {
        return plugin.highscores().getWins(p.getUniqueId()).get("GeoGuessr wins");
    }

    private static List<String> sorted(List<String> parts) {
        return parts.stream().sorted().toList();
    }

    /** The colour of the first coloured part of the line. */
    private static TextColor colour(Component c) {
        if (c.color() != null) {
            return c.color();
        }
        for (Component child : c.children()) {
            TextColor found = colour(child);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private Sign sign(World in, int x, int y, int z) {
        return sign(in, Material.OAK_SIGN, x, y, z);
    }

    private Sign sign(World in, Material type, int x, int y, int z) {
        Block block = in.getBlockAt(x, y, z);
        block.setType(type);
        return (Sign) block.getState();
    }

    private Component front(World in, int x, int y, int z, int line) {
        return ((Sign) in.getBlockAt(x, y, z).getState()).getSide(Side.FRONT).line(line);
    }

    private Path restoreFile() {
        return PluginData.getGeoGuessrRestoreDir().toPath().resolve("restoreGeo.yml");
    }

    /** What 2.6.3 wrote for the sign of {@link #brightSign()}, byte for byte (recorded by the probe on that code). */
    private static final String RESTORE_GEO_263 = "'0':\n  x: 1002.0\n  y: 70.0\n  z: 1000.0\n  '0': " + SECTION
            + "0Bree\n  '1': ''\n  '2': north\n  '3': ''\n";

    /** A sign two blocks from the warp: "Bree" in black on line 0, "north" on line 2, and "back" on its back. */
    private void brightSign() {
        Sign sign = sign(world, 1002, 70, 1000);
        sign.getSide(Side.FRONT).line(0, Component.text("Bree", NamedTextColor.BLACK));
        sign.getSide(Side.FRONT).line(2, Component.text("north"));
        sign.getSide(Side.BACK).line(1, Component.text("back"));
        sign.update();
    }

    private Set<Integer> pluginTaskIds() {
        return server.getScheduler().getPendingTasks().stream().filter(t -> t.getOwner() == plugin)
                .map(BukkitTask::getTaskId).collect(Collectors.toSet());
    }

    // ---------------------------------------------------------------- round start

    @Test
    void roundSendsGuessButton() throws Exception {
        start();
        round();

        for (RecordingPlayer p : List.of(host, p1, p2)) {
            assertEquals(List.of("[MiniGames] Click here to get the Warpbook", "[Hint] Click [Guess] to type your answer.",
                    "[MiniGames] Type the correct warp in the [Guess] box, not in chat."), lines(p));
            assertEquals(new Location(world, 1000, 70, 1000), p.getLocation().toBlockLocation(), "teleported first");
            assertNull(dialogs.last(p), "nothing opens by itself: the player looks around first");
        }
        List<Component> got = received.get(p1);
        Component warpbook = got.get(got.size() - 3);
        assertEquals(NamedTextColor.GOLD, colour(warpbook));
        ClickEvent<?> library = buttonIn(warpbook, "Click here to get the Warpbook");
        assertNotNull(library);
        assertEquals(ClickEvent.Action.SUGGEST_COMMAND, library.action(), "2.6.3's link only fills the chat box");
        assertEquals("/library give Warps", ((ClickEvent.Payload.Text) library.payload()).value());
        assertEquals(NamedTextColor.DARK_GREEN, colour(got.get(got.size() - 2)));
        assertEquals(NamedTextColor.AQUA, colour(got.get(got.size() - 1)));
        assertTrue(game.isPlayerInRound());
    }

    @Test
    void guessButtonOpensTextView() throws Exception {
        start();
        round();

        clickGuess(p1);
        DialogView.Text view = text(p1);
        assertEquals("GeoGuessr", view.title());
        assertEquals("Where are you?\n30 seconds to answer", view.body());
        assertEquals("The warp's name", view.hint());
        assertEquals("", view.initial());
        assertNull(view.error());
        assertEquals(30, view.seconds());
        assertNull(dialogs.last(p2), "only the player who clicked gets a dialog");

        dialogs.respond(p1, DialogResponse.cancel());
        assertEquals(List.of(), lines(p1), "Escape is no guess yet");
        assertTrue(game.isPlayerInRound());

        server.getScheduler().performTicks(10 * 20);
        clickGuess(p1);
        assertEquals(2, shownTo(p1));
        assertEquals("Where are you?\n20 seconds to answer", text(p1).body());
        assertEquals(20, text(p1).seconds());
    }

    @Test
    void emptyGuessReshows() throws Exception {
        start();
        round();
        clickGuess(p1);

        submit(p1, "   ");

        DialogView.Text again = text(p1);
        assertEquals("[Invalid input] You did not type in an answer.", again.error());
        assertEquals("   ", again.initial(), "the dialog comes back with the player's value");
        assertEquals(List.of(), lines(p1), "an empty box is no guess, so there is no echo");
        submit(p1, HELMS_DEEP);
        assertEquals(12, score(p1));
    }

    // ---------------------------------------------------------------- results

    @Test
    void correctNormalisedGuessScores() throws Exception {
        start();
        round();
        lines(host);

        guess(p1, "  helm\u2019s   DEEP ");
        guess(p2, "Helms Deep");
        guess(host, "Helm's Keep");

        assertEquals(List.of("[Your Answer]helm\u2019s DEEP", "[MiniGames] You were the first to guess it correctly!",
                "[MiniGames] You answered this round correctly."), lines(p1));
        assertEquals(List.of("[Your Answer]Helms Deep", "[MiniGames] You answered this round correctly."), lines(p2));
        assertEquals(List.of("[Your Answer]Helm's Keep",
                "[MiniGames] You failed to answer this Round correctly. Correct answer: Helm's Deep"), lines(host));
        assertEquals(NamedTextColor.BLUE, colour(received.get(p1).get(received.get(p1).size() - 3)), "2.6.3's echo colour");
        assertEquals(12, score(p1), "the first correct guess");
        assertEquals(10, score(p2));
        assertEquals(0, score(host));
    }

    @Test
    void wrongGuessNamesTheWarp() throws Exception {
        start();
        round();
        lines(p1);

        guess(p1, "Bree");

        assertEquals(List.of("[Your Answer]Bree",
                "[MiniGames] You failed to answer this Round correctly. Correct answer: Helm's Deep"), lines(p1));
        assertEquals(0, score(p1));
    }

    @Test
    void pointsOffGivesOneEach() throws Exception {
        start();
        run(host, "game deny points");
        round();

        guess(p1, HELMS_DEEP);
        guess(p2, HELMS_DEEP);

        assertEquals(1, score(p1));
        assertEquals(1, score(p2));
    }

    @Test
    void oneGuessPerRound() throws Exception {
        start();
        round();
        guess(p1, "Bree");
        lines(p1);

        submit(p1, HELMS_DEEP);              // the same dialog's Submit again
        clickGuess(p1);                       // and the [Guess] button again

        assertEquals(1, shownTo(p1), "no second dialog after a guess");
        assertEquals(List.of(), lines(p1));
        assertEquals(0, score(p1));
        assertTrue(game.isPlayerInRound(), "P2 and the host are still guessing");
    }

    @Test
    void guessIsNotSentToOthers() throws Exception {
        start();
        RecordingPlayer spectator = member("Spec");
        run(spectator, "game spectate g1");
        round();
        lines(p2);
        lines(host);
        lines(spectator);
        clickGuess(p1);
        while (server.getConsoleSender().nextComponentMessage() != null) { }
        List<String> logged = new ArrayList<>();
        Handler capture = new Handler() {
            @Override public void publish(LogRecord record) {
                logged.add(String.valueOf(record.getMessage()) + " " + record.getThrown());
            }
            @Override public void flush() { }
            @Override public void close() { }
        };
        List<Logger> loggers = List.of(Logger.getLogger(""), Bukkit.getLogger(), plugin.getLogger());
        loggers.forEach(l -> l.addHandler(capture));
        try {
            submit(p1, "Rivendell");
        } finally {
            loggers.forEach(l -> l.removeHandler(capture));
        }

        assertEquals(List.of("[Your Answer]Rivendell",
                "[MiniGames] You failed to answer this Round correctly. Correct answer: Helm's Deep"), lines(p1));
        assertEquals(List.of(), lines(p2));
        assertEquals(List.of(), lines(host));
        assertEquals(List.of(), lines(spectator));
        assertNull(server.getConsoleSender().nextComponentMessage());
        assertTrue(logged.stream().noneMatch(l -> l.contains("Rivendell")), logged.toString());
    }

    // ---------------------------------------------------------------- public chat (R41)

    @Test
    void publicChatDuringAnOpenGuessIsBlockedWithANotice() throws Exception {
        start();
        PaperChat.Relay relay = PaperChat.relay(server, MockBukkit.createMockPlugin("ChatRelay"));
        round();
        lines(p1);
        lines(p2);
        lines(host);

        PaperChat.Result result = PaperChat.chat(server, p1, "Helm's Deep");

        assertTrue(result.legacyCancelled(), "cancelled before a legacy chat listener can pass it on");
        assertTrue(result.cancelled());
        assertEquals(List.of(), relay.legacy);
        assertEquals(List.of(), relay.modern);
        assertEquals(List.of("[MiniGames] Your message wasn't sent: use [Guess] to answer."), lines(p1));
        assertEquals(List.of(), lines(p2));
        assertEquals(List.of(), lines(host));
        assertEquals(0, score(p1), "a chat line is never taken as the guess");
        assertNull(dialogs.last(p1));
        clickGuess(p1);                     // the notice's own [Guess] button opens the dialog
        assertEquals("Where are you?\n30 seconds to answer", text(p1).body());
    }

    @Test
    void chatAfterGuessingGoesThrough() throws Exception {
        start();
        PaperChat.Relay relay = PaperChat.relay(server, MockBukkit.createMockPlugin("ChatRelay"));
        round();
        guess(p1, "Bree");
        lines(p1);

        PaperChat.Result result = PaperChat.chat(server, p1, "gg");

        assertFalse(result.legacyCancelled());
        assertFalse(result.cancelled());
        assertEquals(List.of("P1: gg"), relay.legacy);
        assertEquals(List.of("P1: gg"), relay.modern);
        assertEquals(List.of(), lines(p1));

        server.getScheduler().performTicks(30 * 20);    // the round ends for P2 and the host
        assertFalse(PaperChat.chat(server, p2, "close one").cancelled());
    }

    @Test
    void otherPlayersChatIsUntouched() throws Exception {
        start();
        RecordingPlayer outsider = member("Outsider");
        RecordingPlayer spectator = member("Spec");
        run(spectator, "game spectate g1");
        round();
        lines(outsider);
        lines(spectator);

        assertFalse(PaperChat.chat(server, outsider, "Helm's Deep?").cancelled());
        assertFalse(PaperChat.chat(server, spectator, "they're at Helm's Deep").cancelled());
        assertEquals(List.of(), lines(outsider));
        assertEquals(List.of(), lines(spectator));
    }

    @Test
    void chatIsFreeAgainAfterLeavingOrTheGameEnd() throws Exception {
        start();
        round();
        run(p1, "game leave");
        assertFalse(PaperChat.chat(server, p1, "bye").cancelled(), "a leaver's guess is cancelled, so is the guard");
        run(host, "game end");
        assertFalse(PaperChat.chat(server, p2, "gg").cancelled());
        assertFalse(PaperChat.chat(server, host, "thanks all").cancelled());
    }

    // ---------------------------------------------------------------- the time limit and the round's end

    @Test
    void timeoutSendsTodaysText() throws Exception {
        start();
        round();
        lines(p1);

        server.getScheduler().performTicks(30 * 20 - 1);
        assertEquals(List.of(), lines(p1));
        server.getScheduler().performOneTick();
        assertEquals(List.of("[MiniGames] Time to answer expired. Correct answer: Helm's Deep"), lines(p1));
        assertFalse(game.isPlayerInRound());
    }

    @Test
    void roundEndClosesOurDialog() throws Exception {
        warp("bree", "Bree", 2000, 70, 2000);
        start();
        round();
        String first = warpName();
        clickGuess(p1);
        DialogView roundOneView = dialogs.last(p1);
        ClickEvent<?> roundOneButton = lastGuessButton(p1);
        clickGuess(p2);
        Object otherDialog = new Object();
        plugin.dialogTracker().shown(p2.getUniqueId(), otherDialog);    // another MiniGames dialog replaced P2's
        lines(p1);
        lines(p2);

        server.getScheduler().performTicks(30 * 20);

        assertEquals(List.of("[MiniGames] Time to answer expired. Correct answer: " + first), lines(p1));
        assertEquals(List.of("[MiniGames] Time to answer expired. Correct answer: " + first), lines(p2));
        assertEquals(List.of(p1.getUniqueId()), dialogs.closed(), "only the dialog that is still ours is closed");
        assertTrue(plugin.dialogTracker().isOurs(p2.getUniqueId(), otherDialog));
        assertFalse(plugin.dialogTracker().hasOurForm(p1.getUniqueId()));
        assertFalse(game.isPlayerInRound());

        round();
        String second = warpName();
        lines(p1);
        dialogs.respondTo(roundOneView, typed(second));     // a late Submit from round 1's dialog
        assertTrue(TestClickCallbackProvider.click(roundOneButton, p1));     // and round 1's [Guess]
        assertEquals(List.of(), lines(p1), "nothing from round 1 reaches round 2");
        assertEquals(1, shownTo(p1));
        assertEquals(0, score(p1));

        guess(p1, second);
        assertEquals(12, score(p1), "round 2's own [Guess] works");
    }

    @Test
    void lastGuessEndsTheRoundAndRestoresSigns() throws Exception {
        start();
        brightSign();
        round();
        assertEquals(Component.empty(), front(world, 1002, 70, 1000, 0));

        guess(p1, HELMS_DEEP);
        guess(p2, HELMS_DEEP);
        assertTrue(game.isPlayerInRound());
        guess(host, HELMS_DEEP);

        assertFalse(game.isPlayerInRound());
        assertEquals(Component.text("Bree", NamedTextColor.BLACK), front(world, 1002, 70, 1000, 0));
    }

    @Test
    void lastRoundAnnouncesTheWinner() throws Exception {
        start();
        round();
        lines(host);
        for (RecordingPlayer p : List.of(host, p1, p2)) {
            p.takeTitleParts();
        }

        guess(p1, HELMS_DEEP);
        guess(p2, "Bree");
        guess(host, "Bree");

        assertEquals(sorted(List.of("times 20/80/20", "title " + SECTION + "6Congrats", "subtitle You won the GeoGuessr game.")),
                sorted(p1.takeTitleParts()));
        for (RecordingPlayer p : List.of(p2, host)) {
            assertEquals(sorted(List.of("times 20/80/20", "title " + SECTION + "9Game Over",
                    "subtitle P1 won the GeoGuessr game.")), sorted(p.takeTitleParts()), p.getName());
        }
        assertEquals(1, geoWins(p1));
        assertEquals(0, geoWins(p2));
        assertEquals(SECTION + "eGeoGuessr", game.getBossBar().getTitle());

        lines(host);
        round();
        assertEquals(List.of("[MiniGames] There are no more rounds. Please announce the winners, if not already done."),
                lines(host));
    }

    @Test
    void noSingleWinnerTellsTheManager() throws Exception {
        start();
        round();
        lines(host);

        guess(p1, "Bree");
        guess(p2, "Bree");
        guess(host, "Bree");

        assertEquals(List.of("[Your Answer]Bree",
                "[MiniGames] You failed to answer this Round correctly. Correct answer: Helm's Deep",
                "[MiniGames] There is no single winner. You can announce multiple winners with /game winner"), lines(host));
    }

    @Test
    void roundWithNobodyOnlineStillEnds() throws Exception {
        start();
        brightSign();
        run(host, "game timer 2");
        run(host, "game round 5 30");
        p1.disconnect();
        p2.disconnect();
        host.disconnect();

        server.getScheduler().performTicks(2 * 20 + 1);
        assertTrue(game.isPlayerInRound(), "the round went out to nobody");
        assertEquals(Component.empty(), front(world, 1002, 70, 1000, 0));
        server.getScheduler().performTicks(30 * 20);

        assertFalse(game.isPlayerInRound());
        assertEquals(Component.text("Bree", NamedTextColor.BLACK), front(world, 1002, 70, 1000, 0),
                "its time limit still ends it and puts the sign text back");
    }

    @Test
    void twoRoundCommandsInTheStartDelaySendOneRound() throws Exception {
        warp("bree", "Bree", 2000, 70, 2000);
        start();
        run(host, "game timer 2");
        run(host, "game round 5 30");
        run(host, "game round 5 30");
        lines(p1);

        server.getScheduler().performTicks(2 * 20 + 1);

        assertEquals(List.of("[MiniGames] Click here to get the Warpbook", "[Hint] Click [Guess] to type your answer.",
                "[MiniGames] Type the correct warp in the [Guess] box, not in chat."), lines(p1));
        assertEquals("Round 1 / 2", plain(game.getBoard().getScoreboard().getObjective("geo").displayName()));
    }

    @Test
    void scoreboardAndBossBarCountdownStayAsTheyWere() throws Exception {
        start();
        Objective timer = game.getBoard().getScoreboard().getObjective("timer");
        Objective geo = game.getBoard().getScoreboard().getObjective("geo");
        assertEquals(SECTION + "eGeoGuessr", game.getBossBar().getTitle());
        assertEquals("Round 0 / 1", plain(geo.displayName()));

        round();

        assertEquals(SECTION + "eGeoGuessr: Round 1", game.getBossBar().getTitle());
        assertEquals(30, timer.getScore(SECTION + "e time remaining: ").getScore());
        assertEquals(3, timer.getScore(SECTION + "c players thinking: ").getScore());
        assertEquals("Round 1 / 1", plain(timer.displayName()));
        assertEquals("Round 1 / 1", plain(geo.displayName()));
        assertEquals(3, game.getBossBar().getPlayers().size());
        server.getScheduler().performTicks(20);
        assertEquals(29, timer.getScore(SECTION + "e time remaining: ").getScore());
        guess(p1, "Bree");
        assertEquals(2, timer.getScore(SECTION + "c players thinking: ").getScore());
    }

    // ---------------------------------------------------------------- who gets a dialog

    @Test
    void playerWithOurFormOpenGetsOnlyTheGuessButton() throws Exception {
        start();
        plugin.confirmations().ask(p1, "Sure?", () -> { });
        DialogView confirmation = dialogs.last(p1);
        lines(p1);

        round();

        assertSame(confirmation, dialogs.last(p1), "no guess dialog on top of the form");
        assertEquals(List.of("[MiniGames] Click here to get the Warpbook", "[Hint] Click [Guess] to type your answer.",
                "[MiniGames] Type the correct warp in the [Guess] box, not in chat."), lines(p1));
        assertTrue(plugin.dialogTracker().hasOurForm(p1.getUniqueId()), "the form is still open");

        clickGuess(p1);
        assertEquals("Where are you?\n30 seconds to answer", text(p1).body());
    }

    @Test
    void guessFromAPlayerWhoLostThePermissionIsRefused() throws Exception {
        start();
        RecordingPlayer user = new RecordingPlayer(server, "U1", UUID.randomUUID());
        server.addPlayer(user);
        user.setLocation(world.getSpawnLocation());
        user.addAttachment(plugin, "minigames.user", true);
        run(user, "game join g1");
        round();
        clickGuess(user);
        lines(user);
        for (PermissionAttachmentInfo info : user.getEffectivePermissions()) {
            if (info.getAttachment() != null) {
                info.getAttachment().unsetPermission("minigames.user");
            }
        }

        submit(user, HELMS_DEEP);

        assertEquals(List.of("[MiniGames] You don't have permission to run this command."), lines(user));
        assertEquals(0, score(user));
        assertTrue(game.isPlayerInRound());
    }

    @Test
    void aGuessThatCannotBeShownSaysSo() throws Exception {
        start();
        round();
        lines(p1);
        plugin.setDialogPortForTests(new DialogPort() {
            @Override public void show(Player p, DialogView view, Consumer<DialogResponse> onResponse) {
                throw new IllegalStateException("client can't show dialogs");
            }
            @Override public void close(Player p) { }
        });
        Logger log = plugin.getLogger();
        List<LogRecord> warnings = new ArrayList<>();
        Handler capture = new Handler() {
            @Override public void publish(LogRecord record) { warnings.add(record); }
            @Override public void flush() { }
            @Override public void close() { }
        };
        boolean parentHandlers = log.getUseParentHandlers();
        log.setUseParentHandlers(false);
        log.addHandler(capture);
        try {
            clickGuess(p1);
        } finally {
            log.removeHandler(capture);
            log.setUseParentHandlers(parentHandlers);
        }

        assertEquals(List.of("[MiniGames] The guess couldn't be shown. Click [Guess] in chat to try again."), lines(p1));
        assertEquals(1, warnings.size(), "one WARNING in the server log");
        assertFalse(plugin.dialogTracker().hasOurForm(p1.getUniqueId()));
        plugin.setDialogPortForTests(dialogs);
        guess(p1, HELMS_DEEP);
        assertEquals(12, score(p1));
    }

    // ---------------------------------------------------------------- leaving and ending

    @Test
    void quitCancelsThatPlayersGuess() throws Exception {
        start();
        round();
        clickGuess(p1);
        lines(p1);

        p1.disconnect();

        assertEquals(List.of("[MiniGames] Round cancelled."), lines(p1));
        assertTrue(game.isPlayerInRound(), "P2 and the host are still guessing");
        guess(p2, HELMS_DEEP);
        guess(host, HELMS_DEEP);
        assertFalse(game.isPlayerInRound(), "the quitter no longer holds the round open");
    }

    @Test
    void leaveAndKickCancelTheGuess() throws Exception {
        start();
        round();
        clickGuess(p1);
        lines(p1);
        lines(p2);
        Objective timer = game.getBoard().getScoreboard().getObjective("timer");

        run(p1, "game leave");
        assertEquals(List.of("[MiniGames] Round cancelled.", "[MiniGames] You left the minigame g1."), lines(p1));
        lines(p2);
        run(host, "game kick P2");
        assertEquals(List.of("[MiniGames] Round cancelled.", "[MiniGames] You were kicked from the game by Host."),
                lines(p2));

        assertEquals(List.of(p1.getUniqueId()), dialogs.closed(), "P1's open guess closes; P2 had none open");
        assertEquals(1, timer.getScore(SECTION + "c players thinking: ").getScore());
        dialogs.respond(p1, typed(HELMS_DEEP));
        assertEquals(List.of(), lines(p1), "a late Submit after leaving does nothing");
        assertEquals(0, score(p1));
        assertTrue(game.isPlayerInRound(), "the host is still guessing");
    }

    @Test
    void gameEndCancelsGuessTimers() throws Exception {
        start();
        brightSign();
        Set<Integer> before = pluginTaskIds();
        round();
        clickGuess(p1);
        lines(p1);
        lines(p2);

        run(host, "game end");

        assertEquals(List.of("[MiniGames] Round cancelled.", "[MiniGames] The game g1 ended."), lines(p1));
        assertEquals(List.of("[MiniGames] Round cancelled.", "[MiniGames] The game g1 ended."), lines(p2));
        assertEquals(List.of(p1.getUniqueId()), dialogs.closed());
        Set<Integer> left = pluginTaskIds();
        left.removeAll(before);
        assertEquals(Set.of(), left, "the round's timer and countdown are cancelled");
        assertEquals(Component.text("Bree", NamedTextColor.BLACK), front(world, 1002, 70, 1000, 0), "signs restored");

        lines(host);
        server.getScheduler().performTicks(30 * 20);
        dialogs.respond(p1, typed(HELMS_DEEP));
        for (RecordingPlayer p : List.of(host, p1, p2)) {
            assertEquals(List.of(), lines(p), p.getName() + ": no timeout, no result, no winner after the end");
        }
        assertEquals(0, score(p1));
        assertEquals(0, geoWins(p1));
    }

    @Test
    void serverStopMidRoundRunsNoCallback() throws Exception {
        start();
        brightSign();
        round();
        clickGuess(p1);
        ClickEvent<?> button = lastGuessButton(p1);

        server.getPluginManager().disablePlugin(plugin);
        lines(p1);
        dialogs.respond(p1, typed(HELMS_DEEP));
        TestClickCallbackProvider.click(button, p1);
        server.getScheduler().performTicks(30 * 20);

        assertEquals(List.of(), lines(p1));
        assertEquals(0, score(p1));
        assertEquals(1, shownTo(p1));
        assertEquals(Component.text("Bree", NamedTextColor.BLACK), front(world, 1002, 70, 1000, 0),
                "the stop puts the sign text back");
        assertEquals(GameMode.SURVIVAL, p1.getGameMode(), "and the player");
    }

    @Test
    void endPutsPlayersBack() throws Exception {
        start();
        assertEquals(GameMode.ADVENTURE, p1.getGameMode(), "gm2 forced while playing");
        assertEquals(GameMode.ADVENTURE, p2.getGameMode());
        run(p1, "game leave");
        assertEquals(GameMode.SURVIVAL, p1.getGameMode(), "a leaver gets their own game mode back");
        round();

        run(host, "game end");

        assertEquals(GameMode.SURVIVAL, p2.getGameMode());
        assertSame(server.getScoreboardManager().getMainScoreboard(), p2.getScoreboard());
        assertFalse(game.getBossBar().getPlayers().contains(p2));
    }

    // ---------------------------------------------------------------- signs

    @Test
    void signsHiddenAndRestoredWithSectionText() throws Exception {
        start();
        brightSign();

        round();

        for (int line = 0; line < 4; line++) {
            assertEquals(Component.empty(), front(world, 1002, 70, 1000, line), "front line " + line + " is hidden");
        }
        assertEquals("back", plain(((Sign) world.getBlockAt(1002, 70, 1000).getState()).getSide(Side.BACK).line(1)),
                "the back stays as it was, as in 2.6.3");
        assertEquals(RESTORE_GEO_263, Files.readString(restoreFile()), "the input-and-data.md §3.4 format, with § text");
        try (Stream<Path> files = Files.list(restoreFile().getParent())) {
            assertEquals(List.of("restoreGeo.yml"), files.map(f -> f.getFileName().toString()).toList(),
                    "written whole, with no temp file left behind");
        }

        // Rollback after a crash mid-round: 2.6.3's reader puts the text back from the file 3.0 wrote.
        LegacyReaders.restoreGeoSigns(restoreFile().toFile(), world);
        assertEquals(Component.text("Bree", NamedTextColor.BLACK), front(world, 1002, 70, 1000, 0));
        assertEquals(Component.text("north"), front(world, 1002, 70, 1000, 2));

        server.getScheduler().performTicks(30 * 20);

        assertEquals(Component.text("Bree", NamedTextColor.BLACK), front(world, 1002, 70, 1000, 0));
        assertEquals(Component.text("north"), front(world, 1002, 70, 1000, 2));
    }

    @Test
    void signsStayWhenTheSwitchIsOff() throws Exception {
        start();
        brightSign();
        run(host, "game allow signs");

        round();

        assertEquals(Component.text("Bree", NamedTextColor.BLACK), front(world, 1002, 70, 1000, 0));
    }

    @Test
    void brokenSignIsSkippedAtRoundEnd() throws Exception {
        start();
        brightSign();
        Sign other = sign(world, 998, 70, 1000);
        other.getSide(Side.FRONT).line(0, Component.text("Rohan"));
        other.update();
        round();
        world.getBlockAt(1002, 70, 1000).setType(Material.AIR);    // broken during the round

        server.getScheduler().performTicks(30 * 20);

        assertFalse(game.isPlayerInRound());
        assertEquals(Component.text("Rohan"), front(world, 998, 70, 1000, 0));
    }

    @Test
    void hangingAndNewWoodSignsAreHidden() throws Exception {
        start();
        Sign cherry = sign(world, Material.CHERRY_WALL_SIGN, 1003, 71, 1000);
        cherry.getSide(Side.FRONT).line(0, Component.text("Bree"));
        cherry.update();
        Sign hanging = sign(world, Material.OAK_HANGING_SIGN, 1000, 72, 1003);
        hanging.getSide(Side.FRONT).line(1, Component.text("Prancing Pony", NamedTextColor.DARK_RED));
        hanging.update();

        round();

        assertEquals(Component.empty(), front(world, 1003, 71, 1000, 0), "a cherry wall sign is hidden");
        assertEquals(Component.empty(), front(world, 1000, 72, 1003, 1), "an oak hanging sign is hidden");
        String saved = Files.readString(restoreFile());
        assertTrue(saved.contains("'0': Bree"), saved);
        assertTrue(saved.contains("'1': " + SECTION + "4Prancing Pony"), saved);

        server.getScheduler().performTicks(30 * 20);

        assertEquals(Component.text("Bree"), front(world, 1003, 71, 1000, 0));
        assertEquals(Component.text("Prancing Pony", NamedTextColor.DARK_RED), front(world, 1000, 72, 1003, 1));
    }

    @Test
    void restoreGeoFileIsEmptyAfterASuccessfulRoundEnd() throws Exception {
        start();
        brightSign();
        round();
        assertEquals(RESTORE_GEO_263, Files.readString(restoreFile()));

        server.getScheduler().performTicks(30 * 20);

        assertEquals(Component.text("Bree", NamedTextColor.BLACK), front(world, 1002, 70, 1000, 0));
        assertEquals("", Files.readString(restoreFile()), "every sign came back, so nothing is left to restore");
        try (Stream<Path> files = Files.list(restoreFile().getParent())) {
            assertEquals(List.of("restoreGeo.yml"), files.map(f -> f.getFileName().toString()).toList());
        }
    }

    @Test
    void restoreGeoIsEmptyAfterARoundEndWithABrokenSign() throws Exception {
        start();
        Sign rohan = sign(world, 998, 70, 1000);
        rohan.getSide(Side.FRONT).line(0, Component.text("Rohan"));
        rohan.update();
        brightSign();
        round();
        world.getBlockAt(1002, 70, 1000).setType(Material.AIR);    // broken during the round

        server.getScheduler().performTicks(30 * 20);

        assertEquals(Component.text("Rohan"), front(world, 998, 70, 1000, 0));
        assertEquals("", Files.readString(restoreFile()),
                "the broken sign is dropped: it is no longer a sign, and 2.6.3's reader would throw on it");
    }

    @Test
    void legacy263RestoresignsThrowsOnANonSignEntry() throws Exception {
        Files.createDirectories(restoreFile().getParent());
        sign(world, 5, 64, 5);
        Files.writeString(restoreFile(), entry(0, 6.0, 64.0, 5.0, "gone") + entry(1, 5.0, 64.0, 5.0, SECTION + "0Bree"));

        // 2.6.3's /game restoresigns casts every entry's block to a sign: on a block that isn't one it throws and stops
        assertThrows(ClassCastException.class, () -> LegacyReaders.restoreGeoSigns(restoreFile().toFile(), world));
        assertEquals(Component.empty(), front(world, 5, 64, 5, 0), "the entries after it are never reached");
    }

    @Test
    void aRoundThatHidNothingLeavesAnEarlierRestoreFileAlone() throws Exception {
        start();
        Files.writeString(restoreFile(), RESTORE_GEO_263);          // left by a round a crash interrupted
        round();                                                     // signs on, but no sign near the warp
        assertEquals(RESTORE_GEO_263, Files.readString(restoreFile()), "nothing hidden, nothing written");
        server.getScheduler().performTicks(30 * 20);
        assertEquals(RESTORE_GEO_263, Files.readString(restoreFile()));

        run(host, "game allow signs");
        server.getScheduler().performTicks(30 * 20);
        run(host, "game end");

        assertEquals(RESTORE_GEO_263, Files.readString(restoreFile()), "still there for /game restoresigns");
    }

    @Test
    void roundEndKeepsAnotherLiveGamesBackup() throws Exception {
        westAndEastAreas();
        warp("bree", "Bree", 2000, 70, 2000);
        RecordingPlayer west = member("West");
        RecordingPlayer westPlayer = member("WP");
        RecordingPlayer east = member("East");
        RecordingPlayer eastPlayer = member("EP");
        GeoGuessrGame g1 = otherGame("g1", west, "b", westPlayer);
        GeoGuessrGame g2 = otherGame("g2", east, "c", eastPlayer);
        brightSign();                                               // near Helm's Deep, g1's only warp
        Sign rohan = sign(world, 2002, 70, 2000);                   // near Bree, g2's only warp
        rohan.getSide(Side.FRONT).line(0, Component.text("Rohan"));
        rohan.update();

        run(west, "game round 5 30");
        server.getScheduler().performOneTick();
        run(east, "game round 5 60");
        server.getScheduler().performOneTick();
        assertTrue(g1.isPlayerInRound());
        assertTrue(g2.isPlayerInRound());
        assertEquals(RESTORE_GEO_263 + entry(1, 2002.0, 70.0, 2000.0, "Rohan"), Files.readString(restoreFile()),
                "both live rounds' signs are backed up");

        server.getScheduler().performTicks(30 * 20);              // g1's round ends

        assertFalse(g1.isPlayerInRound());
        assertEquals(Component.text("Bree", NamedTextColor.BLACK), front(world, 1002, 70, 1000, 0));
        assertEquals(entry(0, 2002.0, 70.0, 2000.0, "Rohan"), Files.readString(restoreFile()),
                "g2's round is still on, so its backup stays");

        server.getScheduler().performTicks(30 * 20);              // and g2's

        assertEquals(Component.text("Rohan"), front(world, 2002, 70, 2000, 0));
        assertEquals("", Files.readString(restoreFile()));
    }

    @Test
    void overlappingRoundIsRefused() throws Exception {
        start();
        RecordingPlayer host2 = member("Host2");
        RecordingPlayer q1 = member("Q1");
        GeoGuessrGame g2 = otherGame("g2", host2, "a", q1);       // the same single warp as g1
        brightSign();
        round();
        String backup = Files.readString(restoreFile());
        Location before = q1.getLocation();
        lines(q1);

        run(host2, "game round 5 30");
        assertEquals(List.of("[MiniGames] Another GeoGuessr round is using this area. Wait until it has ended."),
                lines(host2), "refused by the command itself");
        server.getScheduler().performTicks(2);

        assertEquals(List.of(), lines(host2), "and nothing was scheduled");
        assertFalse(g2.isPlayerInRound());
        assertEquals(List.of(), lines(q1), "no round lines");
        assertEquals(before, q1.getLocation(), "nobody teleported");
        assertEquals(backup, Files.readString(restoreFile()), "nothing hidden");

        server.getScheduler().performTicks(30 * 20);               // g1's round ends
        run(host2, "game round 5 30");
        server.getScheduler().performOneTick();
        assertTrue(g2.isPlayerInRound(), "the area is free again");
        assertEquals(1000, q1.getLocation().getBlockX());
    }

    @Test
    void overlapIsCheckedAgainWhenADelayedRoundStarts() throws Exception {
        start();
        RecordingPlayer host2 = member("Host2");
        RecordingPlayer q1 = member("Q1");
        GeoGuessrGame g2 = otherGame("g2", host2, "a", q1);
        run(host2, "game timer 2");
        run(host2, "game round 5 30");                             // nothing live yet: accepted, after 2 s
        round();                                                    // g1 starts at once in the same place
        lines(host2);

        server.getScheduler().performTicks(2 * 20 + 1);

        assertFalse(g2.isPlayerInRound());
        assertTrue(lines(host2).contains(
                "[MiniGames] Another GeoGuessr round is using this area. Wait until it has ended."));
        assertTrue(game.isPlayerInRound());
    }

    @Test
    void secondRestoresignsDoesNotOverwriteEdits() throws Exception {
        sign(world, 5, 64, 5);
        Files.createDirectories(restoreFile().getParent());
        Files.writeString(restoreFile(), entry(0, 5.0, 64.0, 5.0, SECTION + "0Bree") + entry(1, 6.0, 64.0, 5.0, "gone"));
        RecordingPlayer staff = member("Staff");

        run(staff, "game restoresigns");

        assertEquals(List.of("[MiniGames] 1 sign could not be restored, the block is no longer a sign."), lines(staff));
        assertEquals(Component.text("Bree", NamedTextColor.BLACK), front(world, 5, 64, 5, 0));
        assertEquals(entry(0, 6.0, 64.0, 5.0, "gone"), Files.readString(restoreFile()),
                "only the entry it skipped is left, for a try in the right world");

        Sign edited = (Sign) world.getBlockAt(5, 64, 5).getState();
        edited.getSide(Side.FRONT).line(0, Component.text("Archet"));
        edited.update();
        run(staff, "game restoresigns");

        assertEquals(List.of("[MiniGames] 1 sign could not be restored, the block is no longer a sign."), lines(staff));
        assertEquals(Component.text("Archet"), front(world, 5, 64, 5, 0), "the second restore leaves the edit alone");

        sign(world, 6, 64, 5);
        run(staff, "game restoresigns");
        assertEquals(List.of("[MiniGames] The signs were restored."), lines(staff));
        assertEquals("", Files.readString(restoreFile()), "empty after a full success");
    }

    @Test
    void restoresignsAfterASuccessfulRoundDoesNothing() throws Exception {
        start();
        brightSign();
        round();
        server.getScheduler().performTicks(30 * 20);
        Sign edited = (Sign) world.getBlockAt(1002, 70, 1000).getState();
        edited.getSide(Side.FRONT).line(0, Component.text("Archet"));      // a newer edit after the round
        edited.update();
        lines(host);

        run(host, "game restoresigns");

        assertEquals(List.of("[MiniGames] The signs were restored."), lines(host));
        assertEquals(Component.text("Archet"), front(world, 1002, 70, 1000, 0), "no old text over the newer edit");
    }

    @Test
    void restartMidRoundKeepsTheHiddenSignText() throws Exception {
        start();
        brightSign();
        round();
        run(host, "game restart");
        settle(game);

        server.getScheduler().performTicks(30 * 20);

        assertEquals(Component.text("Bree", NamedTextColor.BLACK), front(world, 1002, 70, 1000, 0));
    }

    @Test
    void signTextComesBackWhenTheSwitchFlipsMidRound() throws Exception {
        start();
        brightSign();
        round();
        run(host, "game allow signs");

        server.getScheduler().performTicks(30 * 20);

        assertEquals(Component.text("Bree", NamedTextColor.BLACK), front(world, 1002, 70, 1000, 0));
    }

    @Test
    void restoresignsUsesSendersWorld() throws Exception {
        World other = server.addSimpleWorld("other");
        Block inOther = sign(other, 5, 64, 5).getBlock();
        Block inWorld = sign(world, 5, 64, 5).getBlock();
        Files.createDirectories(restoreFile().getParent());
        Files.writeString(restoreFile(), "'0':\n  x: 5.0\n  y: 64.0\n  z: 5.0\n  '0': " + SECTION + "0Bree\n"
                + "  '1': ''\n  '2': ''\n  '3': ''\n'1':\n  x: 6.0\n  y: 64.0\n  z: 5.0\n  '0': gone\n  '1': ''\n"
                + "  '2': ''\n  '3': ''\n");
        RecordingPlayer staff = member("Staff");
        staff.setLocation(new Location(other, 0, 64, 0));

        run(staff, "game restoresigns");

        assertEquals(List.of("[MiniGames] 1 sign could not be restored, the block is no longer a sign."), lines(staff));
        assertEquals(Component.text("Bree", NamedTextColor.BLACK),
                ((Sign) inOther.getState()).getSide(Side.FRONT).line(0), "restored in the sender's world");
        assertEquals(Component.empty(), ((Sign) inWorld.getState()).getSide(Side.FRONT).line(0),
                "the same place in another world is left alone");
    }

    // ---------------------------------------------------------------- the map

    /**
     * R35 (g): GeoGuessr hides its players on Dynmap for the whole game. One who is offline when they're kicked, or
     * when the game ends, is shown again at their next join: showing needs an online player, and Dynmap keeps its
     * hidden list across restarts.
     */
    @Test
    void playersOfflineAtTheKickOrTheEndAreShownOnTheMapAtRejoin() throws Exception {
        start();
        MapLog map = MapLog.watch(game);
        p1.disconnect();
        p2.disconnect();

        run(host, "game kick P1");
        run(host, "game end");
        assertEquals(List.of("Host"), map.shown, "only the host was there to be shown");
        server.addPlayer(p1);
        server.addPlayer(p2);

        assertEquals(List.of("Host", "P1", "P2"), map.shown);
    }

    // ---------------------------------------------------------------- files

    @Test
    void blacklistKeepsItsFormat() throws Exception {
        Path file = PluginData.getGeoGuessrDir().toPath().resolve("blacklist.yml");
        run(host, "game blacklist add Bree");
        run(host, "game blacklist add Minas Tirith");
        assertEquals("'0': Bree\n'1': Minas Tirith\n", Files.readString(file));

        run(host, "game blacklist delete 0");

        assertEquals("'1': Minas Tirith\n", Files.readString(file));
        try (Stream<Path> files = Files.list(file.getParent())) {
            assertEquals(new HashSet<>(List.of("blacklist.yml", "areas.yml")),
                    files.map(f -> f.getFileName().toString()).collect(Collectors.toSet()), "no temp file left behind");
        }
    }
}
