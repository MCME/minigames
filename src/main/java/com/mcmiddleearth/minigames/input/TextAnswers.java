package com.mcmiddleearth.minigames.input;

import java.util.regex.Pattern;

/**
 * Typed answers. Chat used to arrive trimmed and with runs of spaces collapsed, because the client did that; a
 * dialog's text box sends exactly what was typed, so every typed answer goes through here first (Review Focus 3).
 */
public final class TextAnswers {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);

    private TextAnswers() {
    }

    /** Trims, and turns every run of whitespace of any kind (tabs, non-breaking and ideographic spaces) into one space. */
    public static String normalise(String raw) {
        if (raw == null) {
            return "";
        }
        return WHITESPACE.matcher(raw).replaceAll(" ").strip();
    }
}
