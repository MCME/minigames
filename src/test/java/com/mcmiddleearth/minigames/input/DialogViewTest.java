package com.mcmiddleearth.minigames.input;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** R30(a): a dialog input key uses only {@code [a-z0-9_]}, keys are unique per form, and a box's text fits in it. */
class DialogViewTest {

    private static DialogView.FormField text(String key) {
        return new DialogView.FormField(key, "Label", "", 256, DialogView.FormField.Kind.TEXT);
    }

    @Test
    void aKeyUsesOnlyLowerCaseLettersDigitsAndUnderscores() {
        assertDoesNotThrow(() -> text("choice_a1"));
        for (String bad : new String[] {"Question", "choice-a", "choice a", "", "frage_ä", "a.b"}) {
            assertThrows(IllegalArgumentException.class, () -> text(bad), bad);
        }
        assertThrows(IllegalArgumentException.class, () -> text(null));
    }

    @Test
    void aFormRefusesTwoFieldsWithTheSameKey() {
        assertThrows(IllegalArgumentException.class,
                () -> new DialogView.Form("T", "", List.of(text("question"), text("answer"), text("question")), null, 600));
        assertDoesNotThrow(() -> new DialogView.Form("T", "", List.of(text("question"), text("answer")), null, 600));
    }

    @Test
    void aTextBoxHoldsAtMost256AndItsStartingTextFits() {
        assertThrows(IllegalArgumentException.class,
                () -> new DialogView.FormField("q", "Q", "", 257, DialogView.FormField.Kind.TEXT));
        assertThrows(IllegalArgumentException.class,
                () -> new DialogView.FormField("q", "Q", "", 0, DialogView.FormField.Kind.NUMBER));
        assertThrows(IllegalArgumentException.class,
                () -> new DialogView.FormField("q", "Q", "x".repeat(11), 10, DialogView.FormField.Kind.TEXT));
        assertDoesNotThrow(() -> new DialogView.FormField("t", "T", "true", 0, DialogView.FormField.Kind.TOGGLE));
        assertEquals("", new DialogView.FormField("q", "Q", null, 10, DialogView.FormField.Kind.TEXT).initial());
    }

    @Test
    void withValuesBringsTheEnteredTextBackCutToTheBox() {
        DialogView.Form form = new DialogView.Form("T", "body", List.of(
                new DialogView.FormField("q", "Q", "old", 5, DialogView.FormField.Kind.TEXT),
                new DialogView.FormField("n", "N", "1", 5, DialogView.FormField.Kind.NUMBER)), null, 600);

        DialogView.Form again = form.withValues(Map.of("q", "a long answer"), "Wrong.");

        assertEquals("a lon", again.fields().get(0).initial());
        assertEquals("1", again.fields().get(1).initial(), "a field the response lacks keeps its text");
        assertEquals("Wrong.", again.error());
        assertEquals("body", again.body());
        assertEquals(600, again.seconds());
    }
}
