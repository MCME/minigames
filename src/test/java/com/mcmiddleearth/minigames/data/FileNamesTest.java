package com.mcmiddleearth.minigames.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileNamesTest {

    @TempDir
    File dir;

    @Test
    void rejectsSlash() {
        assertTrue(FileNames.resolve(dir, "sub/evil", "json").isEmpty());
        assertTrue(FileNames.resolve(dir, "/etc/passwd", "json").isEmpty());
    }

    @Test
    void rejectsBackslash() {
        assertTrue(FileNames.resolve(dir, "sub\\evil", "json").isEmpty());
    }

    @Test
    void rejectsDotDot() {
        assertTrue(FileNames.resolve(dir, "..", "json").isEmpty());
        assertTrue(FileNames.resolve(dir, "a..b", "json").isEmpty());
        assertTrue(FileNames.resolve(dir, "../evil", "json").isEmpty());
    }

    @Test
    void acceptsPlainName() {
        Optional<File> file = FileNames.resolve(dir, "my race_1", "json");
        assertTrue(file.isPresent());
        assertEquals(new File(dir, "my race_1.json"), file.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", ".", "..", "...", "\t", "a\0b"})
    void emptyAndDotOnlyNamesRefused(String name) {
        assertTrue(FileNames.resolve(dir, name, "json").isEmpty(), "'" + name + "'");
        assertTrue(FileNames.resolve(dir, name, "mkr").isEmpty(), "'" + name + "'");
    }

    @Test
    void nullNameRefused() {
        assertTrue(FileNames.resolve(dir, null, "json").isEmpty());
    }
}
