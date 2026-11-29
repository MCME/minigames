package com.mcmiddleearth.minigames.raceCheckpoint;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Fix 1.2: restore cleanup tries every file and moves the unreadable ones aside. */
class RestoreCleanupTest {

    @TempDir
    Path dir;

    private Logger log;
    private List<LogRecord> records;

    @BeforeEach
    void setUp() {
        log = Logger.getLogger("RestoreCleanupTest." + System.nanoTime());
        log.setUseParentHandlers(false);
        records = new ArrayList<>();
        log.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                records.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
    }

    /** A gzip file of 51 bytes that holds only a few header-like bytes: what prod's unreadable files look like. */
    private static byte[] headerOnlyGzip() throws IOException {
        byte[] content = new byte[30];
        for (int i = 0; i < content.length; i++) {
            content[i] = (byte) ((i * 7 + 3) % 251);
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
            gzip.write(content);
        }
        return bytes.toByteArray();
    }

    private void twoBrokenFiles() throws IOException {
        byte[] gzip = headerOnlyGzip();
        assertEquals(51, gzip.length);
        Files.write(dir.resolve("raceAStart.res"), gzip);
        Files.write(dir.resolve("raceACheck1.res"), gzip);
    }

    @Test
    void everyUnreadableRestoreFileIsMovedAside() throws IOException {
        twoBrokenFiles();
        Files.writeString(dir.resolve("notes.txt"), "not a restore file");

        int moved = RestoreCleanup.run(dir.toFile(), log);

        assertEquals(2, moved);
        assertFalse(Files.exists(dir.resolve("raceAStart.res")));
        assertFalse(Files.exists(dir.resolve("raceACheck1.res")));
        assertTrue(Files.exists(dir.resolve("unreadable/raceAStart.res")));
        assertTrue(Files.exists(dir.resolve("unreadable/raceACheck1.res")));
        assertEquals(51, Files.size(dir.resolve("unreadable/raceAStart.res")));
        assertTrue(Files.exists(dir.resolve("notes.txt")), "other files stay");
    }

    @Test
    void cleanupLogsOneWarnPerMovedFile() throws IOException {
        twoBrokenFiles();

        RestoreCleanup.run(dir.toFile(), log);

        assertEquals(2, records.size(), records.toString());
        assertTrue(records.stream().allMatch(r -> r.getLevel() == Level.WARNING));
        assertTrue(records.stream().anyMatch(r -> r.getMessage().contains("raceAStart.res")));
        assertTrue(records.stream().anyMatch(r -> r.getMessage().contains("raceACheck1.res")));
    }

    @Test
    void secondRunFindsNothingToDo() throws IOException {
        twoBrokenFiles();
        RestoreCleanup.run(dir.toFile(), log);
        records.clear();

        assertEquals(0, RestoreCleanup.run(dir.toFile(), log));
        assertTrue(records.isEmpty(), "the unreadable folder is not scanned again");
    }

    @Test
    void unreadableFolderIsCreatedOnlyWhenNeeded() throws IOException {
        assertEquals(0, RestoreCleanup.run(dir.toFile(), log));
        try (Stream<Path> files = Files.list(dir)) {
            assertEquals(0, files.count());
        }
        assertEquals(0, RestoreCleanup.run(new File(dir.toFile(), "missing"), log));
    }

    @Test
    void aSecondUnreadableFileWithTheSameNameKeepsBoth() throws IOException {
        Files.write(dir.resolve("raceAStart.res"), headerOnlyGzip());
        RestoreCleanup.run(dir.toFile(), log);
        Files.write(dir.resolve("raceAStart.res"), headerOnlyGzip());

        assertEquals(1, RestoreCleanup.run(dir.toFile(), log));

        try (Stream<Path> files = Files.list(dir.resolve("unreadable"))) {
            assertEquals(2, files.count());
        }
    }
}
