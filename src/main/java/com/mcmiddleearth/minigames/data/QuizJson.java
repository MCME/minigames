package com.mcmiddleearth.minigames.data;

import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.json.simple.parser.ParseException;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

/**
 * Reads quiz JSON files. 2.6.3 wrote them in append mode, so a file can hold several documents one after another
 * (prod has one with 14). The last document is the newest and the biggest, so that one loads.
 */
public final class QuizJson {

    private QuizJson() {
    }

    /**
     * Parses the documents of the file one after another and returns the last. When there is more than one,
     * logs one WARN naming the file.
     *
     * @throws FileNotFoundException if the file does not exist
     * @throws ParseException        if the file, or its last document, is not valid JSON
     */
    public static JSONObject readLast(Path file, Logger log) throws IOException, ParseException {
        String text;
        try {
            text = Files.readString(file, StandardCharsets.UTF_8);
        } catch (NoSuchFileException e) {
            throw new FileNotFoundException(file + " (No such file)");
        }
        List<String> documents = split(text);
        if (documents.size() > 1) {
            log.warning("Quiz file " + file.getFileName() + " holds " + documents.size()
                    + " JSON documents (an older version appended on every save). Loading the last one.");
        }
        String last = documents.isEmpty() ? text : documents.get(documents.size() - 1);
        Object parsed = new JSONParser().parse(last);
        if (!(parsed instanceof JSONObject)) {
            throw new ParseException(ParseException.ERROR_UNEXPECTED_TOKEN, parsed);
        }
        return (JSONObject) parsed;
    }

    /** Splits text into its top-level {...} documents, ignoring braces inside strings. Empty when none start. */
    private static List<String> split(String text) {
        List<String> documents = new ArrayList<>();
        int depth = 0;
        int start = -1;
        boolean inString = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (c == '\\') {
                    i++;
                } else if (c == '"') {
                    inString = false;
                }
            } else if (c == '"') {
                inString = true;
            } else if (c == '{') {
                if (depth++ == 0) {
                    start = i;
                }
            } else if (c == '}' && depth > 0 && --depth == 0) {
                documents.add(text.substring(start, i + 1));
            }
        }
        // An unfinished last document (a cut-off write) is no document: the parser reports it.
        return depth == 0 ? documents : new ArrayList<>();
    }
}
