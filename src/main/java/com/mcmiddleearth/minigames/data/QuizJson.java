package com.mcmiddleearth.minigames.data;

import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.JSONValue;
import org.json.simple.parser.JSONParser;
import org.json.simple.parser.ParseException;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
        Split parts = split0(text);
        // An unfinished last document (a cut-off write) is no document: the parser reports it.
        List<String> documents = parts.truncated() ? new ArrayList<>() : parts.documents();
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

    /** A submission file: {@code submitted.json}, or a review file {@code rYYYY_M_D[_n].json} made from it. */
    public static boolean isSubmissionFile(String fileName) {
        return fileName.equals("submitted.json") || fileName.matches("r\\d{4}_\\d{1,2}_\\d{1,2}(_\\d+)?\\.json");
    }

    /** The questions of every document of a file, without repeats, and whether the file ends in a cut-off one. */
    public record Union(JSONArray questions, boolean incomplete) {
    }

    /**
     * Reads a submission file: every complete document counts, and their questions are merged without repeats
     * (equal JSON content). A cut-off last document is ignored and reported as {@code incomplete}. One WARN
     * names the file when it holds more than one document or a cut-off one.
     *
     * @throws ParseException when no complete document can be read, or one of them is not valid JSON
     */
    public static Union readUnion(Path file, Logger log) throws IOException, ParseException {
        String text;
        try {
            text = Files.readString(file, StandardCharsets.UTF_8);
        } catch (NoSuchFileException e) {
            throw new FileNotFoundException(file + " (No such file)");
        }
        Split split = split0(text);
        if (split.documents().isEmpty()) {
            throw new ParseException(ParseException.ERROR_UNEXPECTED_TOKEN, "no complete JSON document");
        }
        JSONArray merged = new JSONArray();
        Set<String> seen = new HashSet<>();
        for (String document : split.documents()) {
            Object parsed = new JSONParser().parse(document);
            Object questions = ((JSONObject) parsed).get("questions");
            if (!(questions instanceof JSONArray array)) {
                throw new ParseException(ParseException.ERROR_UNEXPECTED_TOKEN, "no questions");
            }
            for (Object question : array) {
                if (seen.add(JSONValue.toJSONString(question))) {
                    merged.add(question);
                }
            }
        }
        if (split.documents().size() > 1 || split.truncated()) {
            log.warning("Submission file " + file.getFileName() + " holds " + split.documents().size()
                    + " complete JSON documents" + (split.truncated() ? " and a cut-off one" : "")
                    + ". Loading the questions of all of them.");
        }
        return new Union(merged, split.truncated());
    }

    private record Split(List<String> documents, boolean truncated) {
    }

    /** Splits text into its top-level {...} documents, ignoring braces inside strings. */
    private static Split split0(String text) {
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
        return new Split(documents, depth != 0);
    }
}
