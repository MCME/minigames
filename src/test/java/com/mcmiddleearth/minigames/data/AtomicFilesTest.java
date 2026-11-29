package com.mcmiddleearth.minigames.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class AtomicFilesTest {

    @TempDir
    Path dir;

    @Test
    void writesWholeFile() throws IOException {
        Path file = dir.resolve("a.json");
        AtomicFiles.writeString(file, "{\"a\":1}");
        assertEquals("{\"a\":1}", Files.readString(file, StandardCharsets.UTF_8));
    }

    @Test
    void overwriteReplacesNotAppends() throws IOException {
        Path file = dir.resolve("a.json");
        AtomicFiles.writeString(file, "first-longer-content");
        AtomicFiles.writeString(file, "second");
        assertEquals("second", Files.readString(file));
    }

    @Test
    void leavesNoTempFile() throws IOException {
        AtomicFiles.writeString(dir.resolve("a.json"), "x");
        AtomicFiles.write(dir.resolve("a.json"), new byte[] {1, 2, 3});
        try (Stream<Path> files = Files.list(dir)) {
            assertEquals(java.util.List.of("a.json"), files.map(p -> p.getFileName().toString()).toList());
        }
    }

    @Test
    void worksInsideSymlinkedFolder() throws IOException {
        Path real = Files.createDirectory(dir.resolve("real"));
        Path link = dir.resolve("link");
        try {
            Files.createSymbolicLink(link, real);
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            assumeTrue(false, "this OS refuses to create symlinks: " + e);
        }
        AtomicFiles.writeString(link.resolve("m.mkr"), "YAW 90.0");
        assertEquals("YAW 90.0", Files.readString(real.resolve("m.mkr")));
        try (Stream<Path> files = Files.list(real)) {
            assertEquals(1, files.count());
        }
    }
}
