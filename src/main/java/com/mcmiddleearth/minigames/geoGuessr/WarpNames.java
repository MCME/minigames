package com.mcmiddleearth.minigames.geoGuessr;

import com.mcmiddleearth.minigames.input.TextAnswers;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * How a guess or a blacklist entry is compared with a warp name (fix #74): case, accents, apostrophes and odd
 * spacing do not count; hyphens and spaces between words do.
 */
public final class WarpNames {

    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern APOSTROPHES = Pattern.compile("['\u2019\u2018`\u00b4]");

    private WarpNames() {
    }

    public static String normalise(String s) {
        String text = TextAnswers.normalise(s).toLowerCase(Locale.ROOT);
        text = MARKS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD)).replaceAll("");
        return APOSTROPHES.matcher(text).replaceAll("");
    }

    public static boolean matches(String guess, String warpName) {
        return normalise(guess).equals(normalise(warpName));
    }
}
