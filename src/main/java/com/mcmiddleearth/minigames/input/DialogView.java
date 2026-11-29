package com.mcmiddleearth.minigames.input;

import java.util.List;

/** What a dialog shows, as data. {@link PaperDialogPort} turns it into a Paper dialog; tests read it as it is. */
public sealed interface DialogView {

    /**
     * A list of buttons, one per label. A single choice returns the clicked label's index (as text) in
     * {@link DialogResponse#button()}. A multi choice shows one toggle per label and a Submit button, and returns
     * the toggles in {@link DialogResponse#values()} under {@code option_<index>} ("true" or "false") with the button
     * {@code submit}. Escape and the Cancel button return {@link DialogResponse#cancel()}. {@code seconds} is how
     * long the buttons work; 0 or less means five minutes. A non-null {@code error} is shown above the body in red.
     */
    record Choice(String title, String body, List<String> labels, boolean multi, int seconds, String error)
            implements DialogView {

        public Choice(String title, String body, List<String> labels, boolean multi, int seconds) {
            this(title, body, labels, multi, seconds, null);
        }
    }

    /**
     * One text box (key {@code answer}) with a Submit and a Cancel button. {@code hint} is the box's label,
     * {@code initial} its starting text, and a non-null {@code error} is shown above the box in red.
     */
    record Text(String title, String body, String hint, String initial, String error, int seconds)
            implements DialogView {
    }

    /** Several fields with a Save and a Cancel button. A non-null {@code error} is shown at the top in red. */
    record Form(String title, List<FormField> fields, String error) implements DialogView {
    }

    /** Yes and No. Escape counts as No. */
    record Confirm(String title, String body) implements DialogView {
    }

    /**
     * One field of a {@link Form}. {@code key} uses only {@code [a-z0-9_]}. TEXT and NUMBER are text boxes (the
     * reader parses a number, and answers a bad one with an error and the form again); TOGGLE is an on/off button
     * whose {@code initial} is "true" or "false". A text box holds at most {@code maxLength} characters, up to 256.
     */
    record FormField(String key, String label, String initial, int maxLength, Kind kind) {

        public enum Kind { TEXT, NUMBER, TOGGLE }
    }
}
