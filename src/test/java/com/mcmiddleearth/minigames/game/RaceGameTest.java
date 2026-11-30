package com.mcmiddleearth.minigames.game;

import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.testutil.LegacyReaders;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import com.mcmiddleearth.minigames.testutil.RaceWorld;
import com.mcmiddleearth.minigames.testutil.RecordingPlayer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.OfflinePlayerMock;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Race on the shared layer (Task 15). The characterisation tests pin 2.6.3's race as the survey records it
 * (games.md §3.3, §4.1, §4.2, §4.6); the fix tests pin fixes 1.3, 1.16 and 2.1 and the prod log row 4 case.
 * Races run for real here: markers are placed and restored in {@link RaceWorld}, and the countdown, the race clock
 * and the checkpoints run on the scheduler.
 */
class RaceGameTest extends MiniGamesTest {

    private static final UUID OLD_RECORD_HOLDER = UUID.fromString("00000000-0000-0000-0000-0000000000ff");
    private static final String GAME_MASTER = "b8d1ce5c-2b38-428c-9bb8-c8ee6ad58c4b";

    /** A small modern marker: a gold block under the check location, which is the checkpoint's own spot, and a
     * glowstone roof. It fits in one chunk around each location used below. */
    private static final String MARKER = "YAW 0.0\n"
            + "0 -1 0 minecraft:gold_block\n"
            + "0 0 0 minecraft:netherrack\n"
            + "-1 3 0 minecraft:glowstone\n"
            + "0 3 0 minecraft:glowstone\n"
            + "1 3 0 minecraft:glowstone\n";

    private static final double START_Z = 104.5;
    private static final double CHECK_Z = 136.5;
    private static final double FINISH_Z = 168.5;
    private static final double TRACK_X = 104.5;
    private static final double SECOND_TRACK_X = 200.5;

    private RaceWorld world;
    private final List<LogRecord> log = new ArrayList<>();
    private final List<Logger> watched = new ArrayList<>();
    private final Handler collect = new Handler() {
        @Override
        public void publish(LogRecord record) {
            log.add(record);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };
    private int nextId = 1;

    @Override
    protected void beforeEnable(Path dataFolder) throws IOException {
        Path races = Files.createDirectories(dataFolder.resolve("Races"));
        Files.createDirectories(races.resolve("markerData"));
        Files.writeString(races.resolve("markerData").resolve("default.mkr"), MARKER);
        Files.writeString(races.resolve("track1.json"), raceJson("Test track"));
        Files.writeString(races.resolve("fast.json"), raceJson("A track with a fast record"));
        Path highscores = Files.createDirectories(dataFolder.resolve("Highscore"));
        Files.writeString(highscores.resolve("racetime.yml"), "fast:\n"
                + "  PB:\n"
                + "    " + OLD_RECORD_HOLDER + ": 1\n"
                + "  Best:\n"
                + "    UUID: " + OLD_RECORD_HOLDER + "\n"
                + "    Time: 1\n");
    }

    private static String raceJson(String description) {
        return "{\"description\":\"" + description + "\","
                + "\"start\":" + checkpointJson(START_Z) + ","
                + "\"finish\":" + checkpointJson(FINISH_Z) + ","
                + "\"checkpoints\":[" + checkpointJson(CHECK_Z) + "]}";
    }

    private static String checkpointJson(double z) {
        return "{\"marker\":\"default\",\"location\":{\"world\":\"world\",\"x\":" + TRACK_X + ",\"y\":5.0,\"z\":" + z
                + ",\"pitch\":0.0,\"yaw\":0.0}}";
    }

    @BeforeEach
    void raceWorld() {
        world = new RaceWorld();
        server.addWorld(world);
        watch(plugin.getLogger());
        watch(Logger.getLogger("com.mcmiddleearth.minigames.raceCheckpoint.Checkpoint"));
    }

    private void watch(Logger logger) {
        logger.addHandler(collect);
        watched.add(logger);
    }

    @AfterEach
    void unwatch() {
        for (Logger logger : watched) {
            logger.removeHandler(collect);
        }
    }

    // ---------------------------------------------------------------- helpers

    private Location at(double x, double z) {
        return new Location(world, x, 5, z, 0f, 0f);
    }

    private RecordingPlayer racer(String name) {
        return racer(name, new UUID(0, nextId++));
    }

    private RecordingPlayer racer(String name, UUID uuid) {
        RecordingPlayer p = new RecordingPlayer(server, name, uuid);
        server.addPlayer(p);
        p.setLocation(at(TRACK_X, START_Z));
        p.setOp(true);
        return p;
    }

    private RaceGame game(String name) {
        return (RaceGame) plugin.games().byName(name).orElseThrow();
    }

    /** Creates a race at x with a start, one checkpoint and a finish set by hand, 32 blocks apart. */
    private RaceGame raceSetByHand(RecordingPlayer manager, String name, double x) {
        manager.setLocation(at(x, START_Z));
        run(manager, "game create race " + name);
        run(manager, "game raceset start");
        manager.setLocation(at(x, CHECK_Z));
        run(manager, "game raceset checkpoint");
        manager.setLocation(at(x, FINISH_Z));
        run(manager, "game raceset finish");
        manager.setLocation(at(x, START_Z));
        return game(name);
    }

    /** Creates a race and loads the race file. */
    private RaceGame raceFromFile(RecordingPlayer manager, String name, String file) {
        manager.setLocation(at(TRACK_X, START_Z));
        run(manager, "game create race " + name);
        run(manager, "game loadrace " + file);
        return game(name);
    }

    /** /game start, then the ten second countdown: the race clock runs from GO. */
    private void startAndGo(RecordingPlayer manager) {
        run(manager, "game start");
        server.getScheduler().performTicks(250);
    }

    private void moveTo(RecordingPlayer p, Location to) {
        Location from = p.getLocation();
        p.setLocation(to);
        server.getPluginManager().callEvent(new PlayerMoveEvent(p, from, to));
    }

    private static int count(PlayerInventory inventory, Material type) {
        int n = 0;
        for (ItemStack item : inventory.getContents()) {
            if (item != null && item.getType() == type) {
                n += item.getAmount();
            }
        }
        return n;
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
        return PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName());
    }

    private List<String> logged(Level atLeast) {
        return log.stream().filter(r -> r.getLevel().intValue() >= atLeast.intValue())
                .map(r -> r.getMessage() + (r.getThrown() == null ? "" : " / " + r.getThrown())).toList();
    }

    private Path restoreDir() {
        return PluginData.getRaceDir().toPath().resolve("restoreData");
    }

    private List<String> restoreFiles() throws IOException {
        if (!Files.isDirectory(restoreDir())) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(restoreDir())) {
            return files.filter(Files::isRegularFile).map(f -> f.getFileName().toString()).sorted().toList();
        }
    }

    private Map<String, byte[]> markerFolder() throws IOException {
        Map<String, byte[]> out = new TreeMap<>();
        try (Stream<Path> files = Files.list(PluginData.getRaceDir().toPath().resolve("markerData"))) {
            for (Path f : (Iterable<Path>) files::iterator) {
                out.put(f.getFileName().toString(), Files.readAllBytes(f));
            }
        }
        return out;
    }

    private YamlConfiguration raceTimes() {
        return LegacyReaders.yaml(new File(PluginData.getHighscoreDir(), "racetime.yml"));
    }

    private static int bx(double x) {
        return (int) Math.floor(x);
    }

    // ------------------------------------------------- characterisation tests

    @Test
    void markersPlacedAndRestoredAfterEnd() throws IOException {
        Map<String, byte[]> markersBefore = markerFolder();
        RecordingPlayer manager = racer("Mgr");
        assertEquals(Material.GRASS_BLOCK, world.typeAt(bx(TRACK_X), 4, bx(CHECK_Z)));
        assertEquals(Material.AIR, world.typeAt(bx(TRACK_X), 8, bx(CHECK_Z)));

        raceSetByHand(manager, "r1", TRACK_X);

        for (double z : new double[] {START_Z, CHECK_Z, FINISH_Z}) {
            assertEquals(Material.GOLD_BLOCK, world.typeAt(bx(TRACK_X), 4, bx(z)), "marker placed at z " + z);
            assertEquals(Material.GLOWSTONE, world.typeAt(bx(TRACK_X) + 1, 8, bx(z)));
        }
        assertEquals(List.of("r1Check1.res", "r1Finish.res", "r1Start.res"), restoreFiles());

        run(manager, "game end");

        for (double z : new double[] {START_Z, CHECK_Z, FINISH_Z}) {
            assertEquals(Material.GRASS_BLOCK, world.typeAt(bx(TRACK_X), 4, bx(z)), "ground back at z " + z);
            assertEquals(Material.AIR, world.typeAt(bx(TRACK_X) + 1, 8, bx(z)));
            assertEquals(Material.AIR, world.typeAt(bx(TRACK_X) - 1, 8, bx(z)));
        }
        assertEquals(List.of(), restoreFiles(), "each restore file is read and deleted");
        assertTrue(Files.isDirectory(PluginData.getRaceDir().toPath().resolve("markerData")));
        Map<String, byte[]> markersAfter = markerFolder();
        assertEquals(markersBefore.keySet(), markersAfter.keySet(), "the marker folder is never replaced");
        for (String name : markersBefore.keySet()) {
            assertTrue(Arrays.equals(markersBefore.get(name), markersAfter.get(name)), name + " unchanged");
        }
        assertTrue(logged(Level.WARNING).isEmpty(), logged(Level.WARNING).toString());
    }

    @Test
    void checkpointsRegisterInSecondConcurrentRace() {
        RecordingPlayer m1 = racer("Mgr1");
        RecordingPlayer m2 = racer("Mgr2");
        raceSetByHand(m1, "r1", TRACK_X);
        raceSetByHand(m2, "r2", SECOND_TRACK_X);
        run(m1, "game ready");
        run(m2, "game ready");
        RecordingPlayer p1 = racer("P1");
        RecordingPlayer p2 = racer("P2");
        p2.setLocation(at(SECOND_TRACK_X, START_Z));
        run(p1, "game join r1");
        run(p2, "game join r2");
        startAndGo(m1);
        startAndGo(m2);
        plainMessages(p1);
        plainMessages(p2);
        p1.takeTitleParts();
        p2.takeTitleParts();

        moveTo(p2, at(SECOND_TRACK_X, CHECK_Z));
        moveTo(p1, at(TRACK_X, CHECK_Z));

        assertTrue(plainMessages(p2).contains("[MiniGames] You reached checkpoint 1."), "the second race counts");
        assertTrue(plainMessages(p1).contains("[MiniGames] You reached checkpoint 1."), "the first race counts");

        moveTo(p2, at(SECOND_TRACK_X, FINISH_Z));
        assertTrue(p2.takeTitleParts().contains("subtitle You are placed 1st."), "the second race's finish counts");
        assertTrue(p1.takeTitleParts().isEmpty(), "r2's winner is not shown in r1");
    }

    @Test
    void checkpointOfTheOtherRaceDoesNotCount() {
        RecordingPlayer m1 = racer("Mgr1");
        RecordingPlayer m2 = racer("Mgr2");
        raceSetByHand(m1, "r1", TRACK_X);
        raceSetByHand(m2, "r2", SECOND_TRACK_X);
        run(m1, "game ready");
        run(m2, "game ready");
        RecordingPlayer p2 = racer("P2");
        p2.setLocation(at(SECOND_TRACK_X, START_Z));
        run(p2, "game join r2");
        startAndGo(m1);
        startAndGo(m2);
        plainMessages(p2);

        moveTo(p2, at(TRACK_X, CHECK_Z));

        assertFalse(plainMessages(p2).contains("[MiniGames] You reached checkpoint 1."));
    }

    @Test
    void checkpointsCountOnlyInOrder() {
        RecordingPlayer manager = racer("Mgr");
        raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        RecordingPlayer p = racer("P1");
        run(p, "game join r1");
        startAndGo(manager);
        plainMessages(p);
        p.takeTitleParts();

        moveTo(p, at(TRACK_X, FINISH_Z));
        assertTrue(p.takeTitleParts().isEmpty(), "the finish does not count before checkpoint 1");

        moveTo(p, at(TRACK_X, CHECK_Z));
        assertEquals(List.of("[MiniGames] You reached checkpoint 1."), plainMessages(p));
        assertEquals(bx(FINISH_Z), p.getCompassTarget().getBlockZ(), "the compass points at the finish next");

        moveTo(p, at(TRACK_X, CHECK_Z + 0.5));
        assertTrue(plainMessages(p).isEmpty(), "a checkpoint counts once");

        moveTo(p, at(TRACK_X, FINISH_Z));
        List<String> titles = p.takeTitleParts();
        assertTrue(titles.contains("title §6FINISH"), titles.toString());
        assertTrue(titles.contains("subtitle You are placed 1st."), titles.toString());
        assertTrue(titles.contains("times 20/80/20"), titles.toString());
    }

    @Test
    void finishTitlesNameThePlaceAndTheWinner() {
        RecordingPlayer manager = racer("Mgr");
        raceFromFile(manager, "r1", "fast");
        run(manager, "game ready");
        RecordingPlayer p1 = racer("P1");
        RecordingPlayer p2 = racer("P2");
        run(p1, "game join r1");
        run(p2, "game join r1");
        startAndGo(manager);
        manager.takeTitleParts();
        p1.takeTitleParts();
        p2.takeTitleParts();

        moveTo(p1, at(TRACK_X, CHECK_Z));
        moveTo(p1, at(TRACK_X, FINISH_Z));

        List<String> winner = p1.takeTitleParts();
        assertTrue(winner.contains("title §6FINISH") && winner.contains("subtitle You are placed 1st."), winner.toString());
        assertFalse(winner.contains("subtitle won the race."), "the winner's own title is FINISH only");
        for (RecordingPlayer other : List.of(manager, p2)) {
            List<String> parts = other.takeTitleParts();
            assertTrue(parts.contains("title §9P1"), parts.toString());
            assertTrue(parts.contains("subtitle won the race."), "the fast record of 1 s stands: " + parts);
            assertTrue(parts.contains("times 20/80/20"), parts.toString());
        }

        moveTo(p2, at(TRACK_X, CHECK_Z));
        moveTo(p2, at(TRACK_X, FINISH_Z));

        assertTrue(p2.takeTitleParts().contains("subtitle You are placed 2nd."));
        assertTrue(p1.takeTitleParts().isEmpty(), "only the first finisher is announced");
    }

    @Test
    void countdownTitlesKeepTheTitleAndChangeTheSubtitle() {
        RecordingPlayer manager = racer("Mgr");
        raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        RecordingPlayer p = racer("P1");
        run(p, "game join r1");
        p.takeTitleParts();

        run(manager, "game start");
        server.getScheduler().performTicks(2);
        assertEquals(List.of("times 20/300/0", "title §cstart in", "subtitle "), sorted(p.takeTitleParts(),
                "times 20/300/0", "title §cstart in", "subtitle "));
        server.getScheduler().performTicks(20);
        assertEquals(List.of("times 0/300/0", "subtitle 10"), p.takeTitleParts(), "no title part: it stays");
        server.getScheduler().performTicks(180);
        List<String> countdown = p.takeTitleParts();
        assertEquals("subtitle 1", countdown.get(countdown.size() - 1), countdown.toString());
        server.getScheduler().performTicks(20);
        List<String> go = p.takeTitleParts();
        assertTrue(go.contains("title §aGO") && go.contains("times 0/30/60"), go.toString());
    }

    // I1 (P57, R52): a double start never leaves a GO task running

    /** A race set by hand and readied, with P1 joined: two racers, the manager among them. */
    private RaceGame readyRace(RecordingPlayer manager, RecordingPlayer p) {
        RaceGame game = raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        run(p, "game join r1");
        p.takeTitleParts();
        plainMessages(manager);
        return game;
    }

    private static long gos(RecordingPlayer p) {
        return p.takeTitleParts().stream().filter(part -> part.equals("title §aGO")).count();
    }

    /**
     * R52: {@code /game start} refuses while the start timer counts down, with the text it gives once the race has
     * started. 2.6.3 refused only after the steady, so a second start in the timer window ran the start twice.
     */
    @Test
    void aSecondStartDuringTheCountdownIsRefused() {
        RecordingPlayer manager = racer("Mgr");
        RecordingPlayer p = racer("P1");
        RaceGame game = readyRace(manager, p);
        run(manager, "game timer 2");
        run(manager, "game start");
        plainMessages(manager);

        run(manager, "game start");

        assertEquals(List.of("[MiniGames] You already started the race."), plainMessages(manager));
        server.getScheduler().performTicks(41 + 20 * 11 + 200);
        assertEquals(1, gos(p), "one countdown, one GO");
        assertTrue(game.isStarted());
    }

    /**
     * I1: a second steady (two starts, as 2.6.3 allowed) cancels the first one's GO task, and the GO task cancels
     * itself: GO comes once, and the board is not rebuilt every second after it. The earlier code cancelled through a
     * field the second start had overwritten, so the first task fired GO every second for the rest of the game.
     */
    @Test
    void goComesOnceAndTheBoardIsNotRebuiltAfterIt() {
        RecordingPlayer manager = racer("Mgr");
        RecordingPlayer p = racer("P1");
        RaceGame game = readyRace(manager, p);

        game.steady();
        game.steady();
        server.getScheduler().performTicks(20 * 11 + 5);
        assertEquals(1, gos(p));
        Objective finish = game.getBoard().getScoreboard().getObjective("FINISH");
        server.getScheduler().performTicks(200);

        assertEquals(0, gos(p), "no GO after the GO");
        assertTrue(finish == game.getBoard().getScoreboard().getObjective("FINISH"),
                "the board keeps its FINISH objective, so a finisher's result stays");
        assertFalse(game.isSteady());
    }

    /** I1: {@code /game stop} during the steady stops it, after a double steady too: no GO ever comes. */
    @Test
    void stopDuringTheSteadyMeansNoGo() {
        RecordingPlayer manager = racer("Mgr");
        RecordingPlayer p = racer("P1");
        RaceGame game = readyRace(manager, p);
        game.steady();
        game.steady();
        server.getScheduler().performTicks(60);

        run(manager, "game stop");
        server.getScheduler().performTicks(400);

        assertEquals(0, gos(p));
        assertFalse(game.isStarted());
    }

    /** The parts in the given order when they hold exactly those, else as they came (so the assertion shows them). */
    private static List<String> sorted(List<String> parts, String... order) {
        List<String> expected = List.of(order);
        if (parts.size() == expected.size() && parts.containsAll(expected)) {
            return expected;
        }
        return parts;
    }

    @Test
    void personalBestWrittenToRacetime() {
        RecordingPlayer manager = racer("Mgr");
        raceFromFile(manager, "r1", "track1");
        assertEquals(List.of("[MiniGames] You created a new Race game.", "[MiniGames] Race loaded from file."),
                plainMessages(manager));
        run(manager, "game ready");
        RecordingPlayer p1 = racer("P1");
        RecordingPlayer p2 = racer("P2");
        run(p1, "game join r1");
        run(p2, "game join r1");

        YamlConfiguration joined = raceTimes();
        assertEquals(manager.getUniqueId().toString(), LegacyReaders.raceBestHolder(joined, "track1"),
                "the manager holds the empty record");
        assertEquals(Integer.MAX_VALUE - 1, LegacyReaders.raceBestTime(joined, "track1"));
        for (RecordingPlayer joiner : List.of(manager, p1, p2)) {
            assertEquals(Integer.MAX_VALUE, LegacyReaders.racePersonalBest(joined, "track1", joiner.getUniqueId()),
                    "a personal best of MAX_VALUE is written at join");
        }

        startAndGo(manager);
        server.getScheduler().performTicks(100);
        plainMessages(p1);
        moveTo(p1, at(TRACK_X, CHECK_Z));
        moveTo(p1, at(TRACK_X, FINISH_Z));

        Objective start = game("r1").getBoard().getScoreboard().getObjective("START");
        int time = start.getScore("    Race Time:").getScore();
        assertTrue(time >= 5, "the race clock counts seconds since GO: " + time);
        YamlConfiguration saved = raceTimes();
        assertEquals(time, LegacyReaders.racePersonalBest(saved, "track1", p1.getUniqueId()));
        assertEquals(p1.getUniqueId().toString(), LegacyReaders.raceBestHolder(saved, "track1"));
        assertEquals(time, LegacyReaders.raceBestTime(saved, "track1"));
        assertEquals(Integer.MAX_VALUE, LegacyReaders.racePersonalBest(saved, "track1", p2.getUniqueId()));
        assertEquals(Map.of("PB", true, "Best", true), Map.of(
                "PB", saved.isConfigurationSection("track1.PB"), "Best", saved.isConfigurationSection("track1.Best")));
        assertEquals(3, saved.getConfigurationSection("track1.PB").getKeys(false).size());
        assertEquals(1, LegacyReaders.wins(LegacyReaders.yaml(new File(PluginData.getHighscoreDir(), "highscore.yml")),
                "race", p1.getUniqueId()));
        List<String> messages = plainMessages(p1);
        assertTrue(messages.contains("[MiniGames] You broke the record of the race."), messages.toString());
        assertTrue(messages.contains("[MiniGames] You got a new personal best with " + time), messages.toString());
        List<String> others = p2.takeTitleParts();
        assertTrue(others.contains("title §9P1") && others.contains("subtitle broke the record of the race and won."),
                others.toString());
    }

    @Test
    void slowerFinishKeepsTheRecordAndThePersonalBest() {
        RecordingPlayer manager = racer("Mgr");
        RecordingPlayer holder = racer("Old", OLD_RECORD_HOLDER);
        raceFromFile(manager, "r1", "fast");
        run(manager, "game ready");
        run(holder, "game join r1");
        startAndGo(manager);
        server.getScheduler().performTicks(60);
        plainMessages(holder);

        moveTo(holder, at(TRACK_X, CHECK_Z));
        moveTo(holder, at(TRACK_X, FINISH_Z));

        YamlConfiguration saved = raceTimes();
        assertEquals(1, LegacyReaders.racePersonalBest(saved, "fast", OLD_RECORD_HOLDER));
        assertEquals(1, LegacyReaders.raceBestTime(saved, "fast"));
        List<String> messages = plainMessages(holder);
        assertFalse(messages.stream().anyMatch(m -> m.contains("personal best") || m.contains("record")),
                messages.toString());
    }

    @Test
    void racestatsShowsThePersonalBestAndTheTopFive() {
        RecordingPlayer manager = racer("Mgr");
        raceFromFile(manager, "r1", "fast");
        run(manager, "game ready");
        RecordingPlayer p1 = racer("P1");
        run(p1, "game join r1");
        plainMessages(p1);

        run(p1, "game racestats");

        List<String> messages = plainMessages(p1);
        assertEquals(2, messages.size(), messages.toString());
        assertEquals("[MiniGames] Your personal best for this race is 2147483647", messages.get(0));
        assertTrue(messages.get(1).startsWith("[MiniGames] These are the Top 5 {"), messages.get(1));
        assertTrue(messages.get(1).contains("=1") && messages.get(1).contains("P1=2147483647")
                && messages.get(1).contains("Mgr=2147483647"), messages.get(1));
    }

    @Test
    void resetscoresResetsTheRecordAndEveryPersonalBest() {
        RecordingPlayer manager = racer("Mgr");
        raceFromFile(manager, "r1", "fast");
        run(manager, "game ready");
        plainMessages(manager);

        run(manager, "game resetscores");

        assertEquals(List.of("[MiniGames] Record of the race was reset."), plainMessages(manager));
        YamlConfiguration saved = raceTimes();
        assertEquals(manager.getUniqueId().toString(), LegacyReaders.raceBestHolder(saved, "fast"));
        assertEquals(Integer.MAX_VALUE, LegacyReaders.raceBestTime(saved, "fast"));
        assertEquals(Integer.MAX_VALUE, LegacyReaders.racePersonalBest(saved, "fast", OLD_RECORD_HOLDER));
    }

    @Test
    void startBoardListsStartersTheRecordAndTheRaceTime() {
        RecordingPlayer manager = racer("Mgr");
        RecordingPlayer holder = racer("Old", OLD_RECORD_HOLDER);
        raceFromFile(manager, "r1", "fast");
        run(manager, "game ready");
        run(holder, "game join r1");
        Objective start = game("r1").getBoard().getScoreboard().getObjective("START");

        assertNotNull(start);
        assertEquals(DisplaySlot.SIDEBAR, start.getDisplaySlot());
        assertEquals(1, start.getScore("Record: Old with").getScore());
        assertEquals(0, start.getScore("Mgr").getScore());
        assertEquals(0, start.getScore("Old").getScore());

        startAndGo(manager);
        server.getScheduler().performTicks(40);
        assertTrue(start.getScore("    Race Time:").getScore() >= 2);
        assertNotNull(game("r1").getBoard().getScoreboard().getObjective("FINISH"));
        assertNotNull(game("r1").getBoard().getScoreboard().getObjective("Check 1 of 1"));
        assertEquals("Checkpoint 1 of 1", PlainTextComponentSerializer.plainText().serialize(
                game("r1").getBoard().getScoreboard().getObjective("Check 1 of 1").displayName()));
    }

    @Test
    void chatTagsUnchanged() {
        RecordingPlayer manager = racer("Mgr");
        RaceGame game = raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        RecordingPlayer p = racer("P1");
        RecordingPlayer master = racer("Master", UUID.fromString(GAME_MASTER));

        assertEquals("§3<Manager ", game.getGameChatTag(manager));
        assertEquals("§9<Racer: ", game.getGameChatTag(p));
        assertEquals("§4<Game Master ", game.getGameChatTag(master));
    }

    @Test
    void elytraMovedToTheInventoryAndCompassAddedOnJoin() {
        RecordingPlayer manager = racer("Mgr");
        raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        RecordingPlayer p = racer("P1");
        p.getInventory().setChestplate(named(Material.ELYTRA, "Wings"));
        p.getInventory().setItem(0, new ItemStack(Material.STICK));

        run(p, "game join r1");

        assertTrue(plainMessages(p).contains("[MiniGames] The elytra was put into your inventory."));
        ItemStack chest = p.getInventory().getChestplate();
        assertTrue(chest == null || chest.getType().isAir());
        assertEquals(1, count(p.getInventory(), Material.ELYTRA));
        assertEquals(1, count(p.getInventory(), Material.COMPASS));
        assertEquals(Material.STICK, p.getInventory().getItem(0).getType());
        assertEquals(bx(TRACK_X), p.getLocation().getBlockX(), "joining teleports to the warp");
    }

    @Test
    void steadyTakesTheHelmetAndTheFinishGivesItBack() {
        RecordingPlayer manager = racer("Mgr");
        raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        RecordingPlayer p = racer("P1");
        p.getInventory().setHelmet(named(Material.IRON_HELMET, "Lid"));
        run(p, "game join r1");
        plainMessages(p);

        run(manager, "game start");
        server.getScheduler().performTicks(2);
        assertEquals(List.of("[MiniGames] You will get your helmet back after the race."), plainMessages(p));
        assertNull(nameOf(p.getInventory().getHelmet()));
        assertTrue(p.hasPotionEffect(PotionEffectType.INVISIBILITY));
        assertEquals(bx(TRACK_X), p.getLocation().getBlockX(), "steady puts the racer on the start");
        server.getScheduler().performTicks(250);

        moveTo(p, at(TRACK_X, CHECK_Z));
        moveTo(p, at(TRACK_X, FINISH_Z));

        assertEquals("Lid", nameOf(p.getInventory().getHelmet()));
        assertFalse(p.hasPotionEffect(PotionEffectType.INVISIBILITY));
    }

    @Test
    void leavingMidRaceGivesTheHelmetBackOnce() {
        RecordingPlayer manager = racer("Mgr");
        raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        RecordingPlayer p = racer("P1");
        RecordingPlayer p2 = racer("P2");
        p.getInventory().setHelmet(named(Material.IRON_HELMET, "Lid"));
        run(p, "game join r1");
        run(p2, "game join r1");
        startAndGo(manager);

        run(p, "game leave");

        assertEquals("Lid", nameOf(p.getInventory().getHelmet()));
        assertEquals(1, count(p.getInventory(), Material.IRON_HELMET), "no second helmet");
        assertFalse(p.hasPotionEffect(PotionEffectType.INVISIBILITY));
    }

    /** Fix round 2 (I1): the helmet given back at the finish never deletes what the racer wears by then. */
    @Test
    void finishingWhileWearingACapKeepsTheCap() {
        RecordingPlayer manager = racer("Mgr");
        raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        RecordingPlayer p = racer("P1");
        p.getInventory().setHelmet(named(Material.IRON_HELMET, "Lid"));
        run(p, "game join r1");
        startAndGo(manager);
        p.getInventory().setHelmet(named(Material.GOLDEN_HELMET, "Cap"));   // put on from the racer's own inventory

        moveTo(p, at(TRACK_X, CHECK_Z));
        moveTo(p, at(TRACK_X, FINISH_Z));

        assertEquals("Lid", nameOf(p.getInventory().getHelmet()), "the helmet taken at the start is back on");
        assertTrue(p.getInventory().containsAtLeast(named(Material.GOLDEN_HELMET, "Cap"), 1), "the Cap is kept");
        assertEquals(1, count(p.getInventory(), Material.IRON_HELMET));
    }

    /** Fix round 2 (I1): a second start (after /game stop) never replaces the helmet held from the first. */
    @Test
    void stopAndStartWithANewHelmetKeepsBothHelmets() {
        RecordingPlayer manager = racer("Mgr");
        raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        RecordingPlayer p = racer("P1");
        run(p, "game join r1");   // bareheaded at join
        p.getInventory().setHelmet(named(Material.IRON_HELMET, "Lid"));
        startAndGo(manager);
        run(manager, "game stop");
        p.getInventory().setHelmet(named(Material.GOLDEN_HELMET, "Cap"));
        startAndGo(manager);

        run(p, "game leave");

        assertTrue(p.getInventory().containsAtLeast(named(Material.IRON_HELMET, "Lid"), 1), "the first helmet");
        assertTrue(p.getInventory().containsAtLeast(named(Material.GOLDEN_HELMET, "Cap"), 1), "the second helmet");
        assertEquals(1, count(p.getInventory(), Material.IRON_HELMET));
        assertEquals(1, count(p.getInventory(), Material.GOLDEN_HELMET));
        // R51: the helmet the first start took is back on the head, as taken; join time doesn't count any more
        assertEquals("Lid", nameOf(p.getInventory().getHelmet()), "the first helmet taken is back on the head");
    }

    /** Fix round 2 (I1, review Minor 1): leaving with a head that is not free doesn't double the join helmet. */
    @Test
    void occupiedHeadLeaveDoesNotDoubleTheJoinHelmet() {
        RecordingPlayer manager = racer("Mgr");
        raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        RecordingPlayer p = racer("P1");
        RecordingPlayer p2 = racer("P2");
        p.getInventory().setHelmet(named(Material.IRON_HELMET, "Lid"));
        run(p, "game join r1");
        run(p2, "game join r1");
        startAndGo(manager);
        p.getInventory().setHelmet(named(Material.GOLDEN_HELMET, "Cap"));

        run(p, "game leave");

        assertEquals("Lid", nameOf(p.getInventory().getHelmet()));
        assertEquals(1, count(p.getInventory(), Material.IRON_HELMET), "one Lid, not two");
        assertTrue(p.getInventory().containsAtLeast(named(Material.GOLDEN_HELMET, "Cap"), 1));
    }

    /**
     * R51 (was R36's "both back"): a racer who swaps helmets between joining and the start, the Lid going into a
     * chest, gets back the Cap the start took, on the head, once. The Lid stays in the chest: the earlier snapshot put
     * the join-time Lid back too, a second Lid.
     */
    @Test
    void aHelmetSwappedBeforeTheStartComesBackAsTakenAndTheStoredOneIsNotDoubled() {
        RecordingPlayer manager = racer("Mgr");
        raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        RecordingPlayer p = racer("P1");
        RecordingPlayer p2 = racer("P2");
        p.getInventory().setHelmet(named(Material.IRON_HELMET, "Lid"));
        run(p, "game join r1");
        run(p2, "game join r1");
        // in the lobby the racer puts the Lid away (in a chest, say) and wears the Cap
        p.getInventory().setHelmet(named(Material.GOLDEN_HELMET, "Cap"));
        startAndGo(manager);
        assertNull(nameOf(p.getInventory().getHelmet()), "the start takes the Cap");

        run(p, "game leave");

        assertEquals("Cap", nameOf(p.getInventory().getHelmet()), "the Cap taken at the start is back on the head");
        assertEquals(1, count(p.getInventory(), Material.GOLDEN_HELMET));
        assertEquals(0, count(p.getInventory(), Material.IRON_HELMET), "the Lid stays in the chest");
    }

    /**
     * R51: armour the race never takes is left alone. A racer who stores the chestplate, leggings, boots and helmet
     * they joined in before the start, or their leggings during the race, gets no second set at the end.
     */
    @Test
    void armourStoredBeforeTheStartOrDuringTheRaceIsNotDoubled() {
        RecordingPlayer manager = racer("Mgr");
        raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        RecordingPlayer p = racer("P1");
        RecordingPlayer p2 = racer("P2");
        p.getInventory().setHelmet(named(Material.IRON_HELMET, "Lid"));
        p.getInventory().setChestplate(named(Material.DIAMOND_CHESTPLATE, "Plate"));
        p.getInventory().setBoots(named(Material.IRON_BOOTS, "Boots"));
        p2.getInventory().setLeggings(named(Material.GOLDEN_LEGGINGS, "Legs"));
        run(p, "game join r1");
        run(p2, "game join r1");
        p.getInventory().setArmorContents(new ItemStack[4]);   // before the start, into a chest
        startAndGo(manager);
        p2.getInventory().setLeggings(null);                    // during the race, into a chest

        run(manager, "game end");

        for (Material own : List.of(Material.IRON_HELMET, Material.DIAMOND_CHESTPLATE, Material.IRON_BOOTS)) {
            assertEquals(0, count(p.getInventory(), own), "no second " + own);
        }
        assertEquals(0, count(p2.getInventory(), Material.GOLDEN_LEGGINGS), "no second leggings");
        assertNull(p.getInventory().getHelmet());
        assertNull(p2.getInventory().getLeggings());
    }

    /** A racer who joins with the Lid, wears the Cap at the start, which takes it, and then logs off. */
    private RecordingPlayer racerWhoseCapWasTakenAndWhoLeft(RecordingPlayer manager) {
        raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        RecordingPlayer p = racer("P1");
        RecordingPlayer p2 = racer("P2");
        p.getInventory().setHelmet(named(Material.IRON_HELMET, "Lid"));
        run(p, "game join r1");
        run(p2, "game join r1");
        p.getInventory().setHelmet(named(Material.GOLDEN_HELMET, "Cap"));
        startAndGo(manager);
        assertNull(nameOf(p.getInventory().getHelmet()), "the start takes the Cap");
        p.disconnect();
        return p;
    }

    /** R51: the Cap the start took is back on the head, once, and the Lid put away before the start isn't doubled. */
    private void assertTakenHelmetBack(RecordingPlayer p) {
        assertEquals("Cap", nameOf(p.getInventory().getHelmet()), "the Cap taken at the start is back on the head");
        assertEquals(1, count(p.getInventory(), Material.GOLDEN_HELMET), "one Cap");
        assertEquals(0, count(p.getInventory(), Material.IRON_HELMET), "the Lid stays where the racer put it");
        assertFalse(p.hasPotionEffect(PotionEffectType.INVISIBILITY));
    }

    /**
     * R35 (f): a racer who is offline when they're kicked gets the helmet the start took back at their next join, as
     * leaving would have given it. The earlier code dropped the Cap with the race.
     */
    @Test
    void anOfflineRacerKickedGetsTheTakenHelmetBackOnRejoin() {
        RecordingPlayer manager = racer("Mgr");
        RecordingPlayer p = racerWhoseCapWasTakenAndWhoLeft(manager);

        run(manager, "game kick P1");
        server.addPlayer(p);

        assertTakenHelmetBack(p);
    }

    /** R35 (f): the same for a racer who is away when the race ends. */
    @Test
    void aRacerAwayAtTheEndGetsTheTakenHelmetBackOnRejoin() {
        RecordingPlayer manager = racer("Mgr");
        RecordingPlayer p = racerWhoseCapWasTakenAndWhoLeft(manager);

        run(manager, "game end");
        server.addPlayer(p);

        assertTakenHelmetBack(p);
    }

    @Test
    void tpcpTeleportsOnceToTheLastCheckpoint() {
        RecordingPlayer manager = racer("Mgr");
        raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        RecordingPlayer p = racer("P1");
        RecordingPlayer p2 = racer("P2");
        run(p, "game join r1");
        run(p2, "game join r1");
        startAndGo(manager);
        moveTo(p, at(TRACK_X, CHECK_Z));
        p.setLocation(at(TRACK_X + 5, CHECK_Z + 10));
        plainMessages(p);

        run(p, "game tpcp");
        assertEquals(bx(CHECK_Z), p.getLocation().getBlockZ(), "back at checkpoint 1");
        assertEquals(bx(TRACK_X), p.getLocation().getBlockX());

        run(p, "game tpcp");
        assertEquals(List.of("[MiniGames] You don´t have a save left."), plainMessages(p));

        run(manager, "game deny save");
        plainMessages(p2);
        run(p2, "game tpcp");
        assertEquals(List.of("[MiniGames] This is not allowed."), plainMessages(p2));
    }

    @Test
    void racersStayNearTheWarpBeforeTheStart() {
        RecordingPlayer manager = racer("Mgr");
        raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        RecordingPlayer p = racer("P1");
        run(p, "game join r1");
        plainMessages(p);

        moveTo(p, at(TRACK_X + 15, START_Z));

        assertEquals(List.of("[MiniGames] You are not allowed to leave game area."), plainMessages(p));
    }

    @Test
    void deadRaceDoesNotRestoreMarkersAgain() throws IOException {
        RecordingPlayer manager = racer("Mgr");
        RaceGame game = raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game end");
        // someone builds where the start marker stood, after the race
        world.getBlockAt(bx(TRACK_X) + 1, 8, bx(START_Z)).setType(Material.OAK_PLANKS);

        manager.disconnect();
        server.getScheduler().performTicks(6001);
        game.end(null);

        assertTrue(log.stream().noneMatch(r -> String.valueOf(r.getMessage()).contains("RestoreFile is missing.")),
                logged(Level.WARNING).toString());
        assertTrue(logged(Level.WARNING).isEmpty(), logged(Level.WARNING).toString());
        assertEquals(Material.OAK_PLANKS, world.typeAt(bx(TRACK_X) + 1, 8, bx(START_Z)),
                "the later build is not overwritten by a second restore");
        assertEquals(List.of(), restoreFiles());
    }

    // ------------------------------------------------------------- fix tests

    private static final String AREA_IN_USE = "[MiniGames] Another race is using this area. Wait until it has ended.";

    private List<String> restoreFilesOf(String game) throws IOException {
        return restoreFiles().stream().filter(f -> f.startsWith(game)).toList();
    }

    /** R37: a second live game can't load a race whose checkpoints lie on a live race's track. */
    @Test
    void secondRaceOnTheSameTrackIsRefused() throws IOException {
        RecordingPlayer m1 = racer("Mgr1");
        RecordingPlayer m2 = racer("Mgr2");
        raceFromFile(m1, "r1", "track1");
        plainMessages(m2);

        RaceGame r2 = raceFromFile(m2, "r2", "track1");

        assertEquals(List.of("[MiniGames] You created a new Race game.", AREA_IN_USE), plainMessages(m2));
        assertFalse(r2.hasStart());
        assertFalse(r2.hasFinish());
        assertEquals(List.of(), restoreFilesOf("r2"), "nothing of r2 was placed");
        assertEquals(3, restoreFilesOf("r1").size());
        assertEquals("temporaryRace", r2.getRaceName(), "the refused file is not r2's race");
    }

    /** R37: raceset refuses a start or a checkpoint within 21 blocks of another live race's checkpoint. */
    @Test
    void overlappingRaceSetIsRefused() throws IOException {
        RecordingPlayer m1 = racer("Mgr1");
        RecordingPlayer m2 = racer("Mgr2");
        raceSetByHand(m1, "r1", TRACK_X);
        m2.setLocation(at(SECOND_TRACK_X, START_Z));
        run(m2, "game create race r2");
        plainMessages(m2);

        m2.setLocation(at(TRACK_X + 15, START_Z));
        run(m2, "game raceset start");
        m2.setLocation(at(TRACK_X, FINISH_Z + 10));
        run(m2, "game raceset checkpoint");

        assertEquals(List.of(AREA_IN_USE, AREA_IN_USE), plainMessages(m2));
        assertFalse(game("r2").hasStart());
        assertTrue(game("r2").getCheckpointManager().getCheckpoints().isEmpty());
        assertEquals(List.of(), restoreFilesOf("r2"));
        assertEquals(Material.GRASS_BLOCK, world.typeAt(bx(TRACK_X) + 15, 4, bx(START_Z)), "nothing placed");

        m2.setLocation(at(SECOND_TRACK_X, START_Z));
        run(m2, "game raceset start");
        assertEquals(List.of("[MiniGames] Start location saved."), plainMessages(m2), "a free area is fine");
    }

    /** R37: with the second game refused, both games ending leave the ground as it was before either race. */
    @Test
    void twoGamesOnTheSameTrackEndWithTheGroundBack() {
        RecordingPlayer m1 = racer("Mgr1");
        RecordingPlayer m2 = racer("Mgr2");
        raceFromFile(m1, "r1", "track1");
        raceFromFile(m2, "r2", "track1");

        run(m1, "game end");
        run(m2, "game end");

        for (double z : new double[] {START_Z, CHECK_Z, FINISH_Z}) {
            assertEquals(Material.GRASS_BLOCK, world.typeAt(bx(TRACK_X), 4, bx(z)), "ground back at z " + z);
            assertEquals(Material.AIR, world.typeAt(bx(TRACK_X), 8, bx(z)), "no glowstone left at z " + z);
        }
    }

    @Test
    void endRestoresElytraAndCompassSlot() {
        RecordingPlayer manager = racer("Mgr");
        raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        RecordingPlayer p = racer("P1");
        RecordingPlayer leaver = racer("P2");
        for (RecordingPlayer racer : List.of(p, leaver)) {
            racer.getInventory().setChestplate(named(Material.ELYTRA, "Wings"));
            racer.getInventory().setItem(0, new ItemStack(Material.STICK));
            run(racer, "game join r1");
        }

        run(leaver, "game leave");
        run(manager, "game end");

        for (RecordingPlayer racer : List.of(p, leaver)) {
            assertEquals("Wings", nameOf(racer.getInventory().getChestplate()), racer.getName());
            assertEquals(1, count(racer.getInventory(), Material.ELYTRA), racer.getName() + ": no second elytra");
            assertEquals(0, count(racer.getInventory(), Material.COMPASS), racer.getName() + ": the compass goes");
            assertEquals(Material.STICK, racer.getInventory().getItem(0).getType());
        }
    }

    @Test
    void fullInventoryKeepsTheElytra() {
        RecordingPlayer manager = racer("Mgr");
        raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        RecordingPlayer p = racer("P1");
        p.getInventory().setChestplate(named(Material.ELYTRA, "Wings"));
        for (int slot = 0; slot < 36; slot++) {
            p.getInventory().setItem(slot, new ItemStack(Material.STONE, 64));
        }
        run(p, "game join r1");

        run(manager, "game end");

        assertEquals("Wings", nameOf(p.getInventory().getChestplate()), "2.6.3 deleted it; the snapshot keeps it");
        assertEquals(36 * 64, count(p.getInventory(), Material.STONE));
    }

    @Test
    void compassTargetBackAfterEnd() {
        RecordingPlayer manager = racer("Mgr");
        raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        RecordingPlayer p = racer("P1");
        Location home = new Location(world, -40, 5, -40);
        p.setCompassTarget(home);
        run(p, "game join r1");
        startAndGo(manager);
        assertEquals(bx(CHECK_Z), p.getCompassTarget().getBlockZ(), "the race points the compass at checkpoint 1");

        run(manager, "game end");

        assertEquals(home, p.getCompassTarget());
    }

    @Test
    void leavingDuringTheCountdownTakesTheCageAway() {
        RecordingPlayer manager = racer("Mgr");
        raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        RecordingPlayer p = racer("P1");
        RecordingPlayer p2 = racer("P2");
        run(p, "game join r1");
        run(p2, "game join r1");
        run(manager, "game start");
        server.getScheduler().performTicks(2);
        List<RecordingPlayer.BlockChange> cage = p.takeBlockChanges();
        assertFalse(cage.isEmpty());
        assertTrue(cage.stream().allMatch(c -> c.shown() == Material.BARRIER || c.shown() == Material.BEDROCK));

        run(p, "game leave");

        List<RecordingPlayer.BlockChange> after = p.takeBlockChanges();
        assertEquals(cage.size(), after.size(), "every cage block is sent again: " + after);
        for (RecordingPlayer.BlockChange change : after) {
            assertEquals(world.typeAt(change.x(), change.y(), change.z()), change.shown());
        }
    }

    @Test
    void kickingAnOfflineRacerRemovesThem() {
        RecordingPlayer manager = racer("Mgr");
        RaceGame game = raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        RecordingPlayer p = racer("P1");
        run(p, "game join r1");
        p.disconnect();
        plainMessages(manager);

        run(manager, "game kick P1");

        assertTrue(plainMessages(manager).contains("[MiniGames] You kicked P1 from game."));
        assertFalse(game.isInGame(p.getUniqueId()));
    }

    /**
     * On a server, an offline player reaches removePlayer as an OfflinePlayer that is no Player (MockBukkit hands
     * the kick above a PlayerMock). 2.6.3 cast it to Player and threw (games.md §3.3).
     */
    @Test
    void removingAnOfflineRacerDoesNotThrow() {
        RecordingPlayer manager = racer("Mgr");
        RaceGame game = raceSetByHand(manager, "r1", TRACK_X);
        run(manager, "game ready");
        RecordingPlayer p = racer("P1");
        run(p, "game join r1");
        p.disconnect();

        game.removePlayer(new OfflinePlayerMock(p.getUniqueId(), "P1"));

        assertFalse(game.isInGame(p.getUniqueId()));
    }

    @Test
    void loadraceUnknownNameAnswersNotFound() {
        RecordingPlayer manager = racer("Mgr");
        manager.setLocation(at(TRACK_X, START_Z));
        run(manager, "game create race r1");
        plainMessages(manager);

        run(manager, "game loadrace nosuchrace");

        assertEquals(List.of("[MiniGames] File not found."), plainMessages(manager));
        assertEquals(List.of(), logged(Level.WARNING), "no stack trace for a race file that isn't there");
    }
}
