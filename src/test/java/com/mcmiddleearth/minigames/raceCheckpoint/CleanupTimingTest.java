package com.mcmiddleearth.minigames.raceCheckpoint;

import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.bukkit.event.server.ServerLoadEvent;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** R28: the restore cleanup runs when the server has loaded, not from onEnable. */
class CleanupTimingTest extends MiniGamesTest {

    private Path restoreDir;

    @Override
    protected void beforeEnable(Path dataFolder) throws IOException {
        restoreDir = Files.createDirectories(dataFolder.resolve("Races").resolve("restoreData"));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
            gzip.write(new byte[] {1, 2, 3});
        }
        Files.write(restoreDir.resolve("raceAStart.res"), bytes.toByteArray());
    }

    @Test
    void cleanupRunsOnServerLoadNotOnEnable() {
        assertTrue(Files.exists(restoreDir.resolve("raceAStart.res")), "onEnable must not touch the restore files");

        server.getPluginManager().callEvent(new ServerLoadEvent(ServerLoadEvent.LoadType.STARTUP));

        assertFalse(Files.exists(restoreDir.resolve("raceAStart.res")));
        assertTrue(Files.exists(restoreDir.resolve("unreadable").resolve("raceAStart.res")));
    }

    @Test
    void cleanupAlsoRunsAfterAReload() throws IOException {
        server.getPluginManager().callEvent(new ServerLoadEvent(ServerLoadEvent.LoadType.RELOAD));

        assertFalse(Files.exists(restoreDir.resolve("raceAStart.res")));
    }

    @Test
    void softdependNamesMultiverse() throws IOException {
        try (var yml = CleanupTimingTest.class.getResourceAsStream("/plugin.yml")) {
            var description = new org.bukkit.plugin.PluginDescriptionFile(yml);
            assertTrue(description.getSoftDepend().contains("Multiverse-Core"));
        } catch (org.bukkit.plugin.InvalidDescriptionException e) {
            throw new IOException(e);
        }
    }
}
