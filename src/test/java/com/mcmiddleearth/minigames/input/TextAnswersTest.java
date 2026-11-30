package com.mcmiddleearth.minigames.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextAnswersTest {

    @Test
    void normaliseTrimsAndCollapses() {
        assertEquals("Helm's Deep", TextAnswers.normalise("  Helm's   Deep "));
    }

    @Test
    void normaliseCollapsesAnyUnicodeWhitespace() {
        assertEquals("a b c d", TextAnswers.normalise("\ta  b c\n\r d　"));
    }

    @Test
    void normaliseKeepsCurlyApostropheAndCase() {
        assertEquals("Helm’s Deep", TextAnswers.normalise("Helm’s   Deep"));
    }

    @Test
    void normaliseOfBlankIsEmpty() {
        assertEquals("", TextAnswers.normalise("    \t"));
        assertEquals("", TextAnswers.normalise(null));
    }
}
