package com.mcmiddleearth.minigames.geoGuessr;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Fix #74: a guess matches a warp name ignoring case, accents, apostrophes and odd spacing. */
class WarpNamesTest {

    @Test
    void ignoresCase() {
        assertTrue(WarpNames.matches("MINAS TIRITH", "Minas Tirith"));
    }

    @Test
    void ignoresAccents() {
        assertTrue(WarpNames.matches("amon din", "Amon Dîn"));
        assertTrue(WarpNames.matches("Amon Dîn", "amon din"));
    }

    @Test
    void ignoresApostrophes() {
        assertTrue(WarpNames.matches("Helms Deep", "Helm's Deep"));
    }

    @Test
    void curlyApostropheAndExtraSpacesMatch() {
        assertTrue(WarpNames.matches("  helm’s   deep", "Helm's Deep"));
        assertTrue(WarpNames.matches("helm‘s deep", "Helm's Deep"));
        assertTrue(WarpNames.matches("helm`s deep", "Helm's Deep"));
        assertTrue(WarpNames.matches("helm´s deep", "Helm's Deep"));
    }

    @Test
    void hyphenStillCounts() {
        assertFalse(WarpNames.matches("Crossroads", "Cross-roads"));
    }

    @Test
    void differentNamesDoNotMatch() {
        assertFalse(WarpNames.matches("Helm", "Helm's Deep"));
        assertEquals("helms deep", WarpNames.normalise(" Helm’s   DEEP "));
    }
}
