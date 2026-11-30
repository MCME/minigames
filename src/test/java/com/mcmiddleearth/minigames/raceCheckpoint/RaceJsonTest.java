package com.mcmiddleearth.minigames.raceCheckpoint;

import com.mcmiddleearth.minigames.testutil.LegacyReaders;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.bukkit.Location;
import org.bukkit.World;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Race layout files: numbers are written as decimals, and read whether they are decimals or whole numbers. */
class RaceJsonTest extends MiniGamesTest {

    private CheckpointManager raceWithWholeNumberLocations() throws ReflectiveOperationException {
        World world = server.getWorld("world");
        CheckpointManager manager = new CheckpointManager("race1");
        set(manager, "start", Checkpoint.withoutPlacing(new Location(world, 100, 64, -3, 90f, 0f), "race1Start", "default"));
        set(manager, "finish", Checkpoint.withoutPlacing(new Location(world, -20, 70, 5, -182.3998f, 12.5f), "race1Finish", "default"));
        manager.getCheckpoints().add(Checkpoint.withoutPlacing(new Location(world, 0, 65, 0, 0f, 0f), "race1Check1", "default"));
        return manager;
    }

    private static void set(CheckpointManager manager, String field, Checkpoint value) throws ReflectiveOperationException {
        Field f = CheckpointManager.class.getDeclaredField(field);
        f.setAccessible(true);
        f.set(manager, value);
    }

    @Test
    void raceNumbersWrittenAsDecimals() throws Exception {
        player("Anyone");
        File file = new File(dataFolder().toFile(), "r.json");

        raceWithWholeNumberLocations().saveRace(file, "A race");

        String text = Files.readString(file.toPath());
        assertTrue(text.contains("\"x\":100.0"), text);
        assertTrue(text.contains("\"y\":64.0"), text);
        assertTrue(text.contains("\"z\":-3.0"), text);
        assertTrue(text.contains("\"yaw\":90.0"), text);
        assertTrue(text.contains("\"pitch\":0.0"), text);
        assertTrue(text.contains("\"yaw\":-182.3998"), "float angles keep their float text: " + text);
        assertTrue(text.contains("\"pitch\":12.5"), text);
        // 2.6.3 casts every number to Double.
        assertEquals(3, LegacyReaders.readAllRaceLocations(LegacyReaders.wholeFileDocument(file.toPath())));
    }

    @Test
    void raceJsonWithIntegersLoads() throws Exception {
        player("Anyone");
        JSONObject checkpoint = (JSONObject) new JSONParser().parse(
                "{\"marker\":\"default\",\"location\":{\"world\":\"world\",\"x\":100,\"y\":64,\"z\":-3,\"pitch\":0,\"yaw\":90}}");

        Location loc = CheckpointManager.readLocation(checkpoint, "location");

        assertEquals(100.0, loc.getX());
        assertEquals(64.0, loc.getY());
        assertEquals(-3.0, loc.getZ());
        assertEquals(90f, loc.getYaw());
        assertEquals(0f, loc.getPitch());
        assertEquals("world", loc.getWorld().getName());
    }

    @Test
    void decimalsStillLoadAndAnUnknownWorldGivesNull() throws Exception {
        player("Anyone");
        JSONObject checkpoint = (JSONObject) new JSONParser().parse(
                "{\"location\":{\"world\":\"world\",\"x\":1.5,\"y\":64.0,\"z\":-3.25,\"pitch\":12.5,\"yaw\":-182.3998}}");
        Location loc = CheckpointManager.readLocation(checkpoint, "location");
        assertEquals(1.5, loc.getX());
        assertEquals(-182.3998f, loc.getYaw());

        JSONObject elsewhere = (JSONObject) new JSONParser().parse(
                "{\"location\":{\"world\":\"gone\",\"x\":1,\"y\":2,\"z\":3,\"pitch\":0,\"yaw\":0}}");
        assertNull(CheckpointManager.readLocation(elsewhere, "location"));
    }
}
