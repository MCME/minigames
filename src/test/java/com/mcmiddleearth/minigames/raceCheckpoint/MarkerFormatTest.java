package com.mcmiddleearth.minigames.raceCheckpoint;

import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.testutil.LogCapture;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.bukkit.Location;
import org.bukkit.World;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.LogRecord;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkerFormatTest extends MiniGamesTest {

    private static final Path FIXTURES = Path.of("src", "test", "resources", "fixtures");

    private Path markerDir() throws IOException {
        return Files.createDirectories(PluginData.getRaceDir().toPath().resolve("markerData"));
    }

    /** The plugin's log from now on, kept out of the test output; closed by the test (R35 d). */
    private LogCapture captureLog() {
        return LogCapture.of(plugin.getLogger());
    }

    private Location spawn() {
        World world = server.getWorld("world");
        return world.getSpawnLocation();
    }

    @Test
    void legacyMarkerFailsWithOneErrorAndIsNotRewritten() throws IOException {
        player("Anyone");
        for (String name : new String[] {"default.mkr", "default_d.mkr"}) {
            Files.copy(FIXTURES.resolve(name), markerDir().resolve(name));
        }
        byte[] before = Files.readAllBytes(markerDir().resolve("default.mkr"));
        byte[] beforeDiagonal = Files.readAllBytes(markerDir().resolve("default_d.mkr"));
        List<LogRecord> records;
        Checkpoint checkpoint;
        try (LogCapture log = captureLog()) {
            checkpoint = new Checkpoint(spawn(), "legacyCheck", "default");
            records = log.records();
        }

        List<LogRecord> errors = records.stream().filter(r -> r.getLevel().intValue() >= Level.SEVERE.intValue()).toList();
        assertEquals(1, errors.size(), errors.toString());
        assertTrue(errors.get(0).getMessage().contains("default.mkr"), errors.get(0).getMessage());
        assertArrayEquals(before, Files.readAllBytes(markerDir().resolve("default.mkr")));
        assertArrayEquals(beforeDiagonal, Files.readAllBytes(markerDir().resolve("default_d.mkr")));
        assertFalse(new File(PluginData.getRaceDir(), "restoreData/legacyCheck.res").exists(), "nothing was placed");
        assertTrue(checkpoint.getCheckLocList().isEmpty());
    }

    @Test
    void modernMarkerLoads() throws IOException {
        player("Anyone");
        String modern = "YAW 90.0\n"
                + "0 0 0 minecraft:stone\n"
                + "1 0 0 minecraft:oak_wall_sign[facing=south,waterlogged=false]\n"
                + "0 1 0 minecraft:netherrack\n";
        Files.writeString(markerDir().resolve("modern.mkr"), modern);
        List<LogRecord> records;
        Checkpoint checkpoint;
        try (LogCapture log = captureLog()) {
            // MockBukkit can't take the chunk snapshot that placing a marker needs, so only the reading is run.
            checkpoint = Checkpoint.withoutPlacing(spawn(), "modernCheck", "modern");
            assertTrue(checkpoint.loadMarkerFromFile());
            records = log.records();
        }

        assertTrue(records.stream().noneMatch(r -> r.getLevel().intValue() >= Level.SEVERE.intValue()), records.toString());
        assertEquals(2, checkpoint.markerBlockCount(), "stone and the sign are placed");
        assertEquals(1, checkpoint.getCheckLocList().size(), "the netherrack is a check location");
    }

    @Test
    void checkpointWithTraversalNameWritesNoRestoreFileOutsideTheFolder() throws IOException {
        player("Anyone");
        Files.copy(Path.of("src", "test", "resources", "fixtures", "default.mkr"), markerDir().resolve("default.mkr"));
        Path outside = dataFolder().getParent().resolve("evilStart.res");
        List<LogRecord> records;
        try (LogCapture log = captureLog()) {
            new Checkpoint(spawn(), "../../evilStart", "default");
            records = log.records();
        }

        assertFalse(Files.exists(outside));
        assertFalse(Files.exists(PluginData.getRaceDir().toPath().resolve("../evilStart.res")));
        assertTrue(records.stream().anyMatch(r -> r.getMessage().contains("not a valid file name")), records.toString());
    }
}
