package com.mcmiddleearth.minigames.raceCheckpoint;

import com.mcmiddleearth.minigames.testutil.LogCapture;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.bukkit.event.server.ServerLoadEvent;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Level;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

    /** The server's load event, with the one WARN for the unreadable file asserted and kept out of the output. */
    private void serverLoad(ServerLoadEvent.LoadType type) {
        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            server.getPluginManager().callEvent(new ServerLoadEvent(type));
            assertEquals(List.of("Race marker restore file raceAStart.res can't be restored (EOFException). Moved to "
                    + "unreadable/raceAStart.res."), log.messagesAtLeast(Level.WARNING));
        }
    }

    @Test
    void cleanupRunsOnServerLoadNotOnEnable() {
        assertTrue(Files.exists(restoreDir.resolve("raceAStart.res")), "onEnable must not touch the restore files");

        serverLoad(ServerLoadEvent.LoadType.STARTUP);

        assertFalse(Files.exists(restoreDir.resolve("raceAStart.res")));
        assertTrue(Files.exists(restoreDir.resolve("unreadable").resolve("raceAStart.res")));
    }

    @Test
    void cleanupAlsoRunsAfterAReload() throws IOException {
        serverLoad(ServerLoadEvent.LoadType.RELOAD);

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
