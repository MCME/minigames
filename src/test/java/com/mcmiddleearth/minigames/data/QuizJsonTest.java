package com.mcmiddleearth.minigames.data;

import com.mcmiddleearth.minigames.testutil.LegacyReaders;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.ParseException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuizJsonTest {

    @TempDir
    Path dir;

    private static final Path FIXTURES = Path.of("src", "test", "resources", "fixtures");

    private static List<LogRecord> capture(Logger log) {
        List<LogRecord> records = new ArrayList<>();
        log.setUseParentHandlers(false);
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
        return records;
    }

    @Test
    void stackedQuizLoadsLastDocument() throws Exception {
        Path file = dir.resolve("r2024_3_7.json");
        Files.copy(FIXTURES.resolve("stacked-quiz.json"), file);
        Logger log = Logger.getLogger("QuizJsonTest.stacked");
        List<LogRecord> records = capture(log);

        JSONObject last = QuizJson.readLast(file, log);

        assertEquals(3, ((JSONArray) last.get("questions")).size());
        assertEquals("copy 3", last.get("description"));
        assertEquals(1, records.size());
        assertEquals(Level.WARNING, records.get(0).getLevel());
        assertTrue(records.get(0).getMessage().contains("r2024_3_7.json"), records.get(0).getMessage());
    }

    @Test
    void singleDocumentLoadsWithoutWarning() throws Exception {
        Path file = dir.resolve("one.json");
        Files.writeString(file, "{\"questions\":[],\"description\":\"d {not a brace} \\\"}\"}");
        Logger log = Logger.getLogger("QuizJsonTest.single");
        List<LogRecord> records = capture(log);

        JSONObject doc = QuizJson.readLast(file, log);

        assertEquals("d {not a brace} \"}", doc.get("description"));
        assertTrue(records.isEmpty());
    }

    @Test
    void missingFileIsFileNotFound() {
        assertThrows(FileNotFoundException.class,
                () -> QuizJson.readLast(dir.resolve("none.json"), Logger.getLogger("QuizJsonTest.missing")));
    }

    @Test
    void garbageIsAParseException() throws IOException {
        Path file = dir.resolve("bad.json");
        Files.writeString(file, "not json at all");
        assertThrows(ParseException.class, () -> QuizJson.readLast(file, Logger.getLogger("QuizJsonTest.bad")));
    }

    @Test
    void the2_6_3ReaderStillRefusesTheStackedFixture() {
        // Documents why 2.6.3 can't load prod's r2024_3_7.json, and why 3.0 must never write one.
        assertThrows(ParseException.class,
                () -> LegacyReaders.wholeFileDocument(FIXTURES.resolve("stacked-quiz.json")));
    }
}
