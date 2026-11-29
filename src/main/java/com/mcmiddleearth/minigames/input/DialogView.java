package com.mcmiddleearth.minigames.input;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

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

    /**
     * Several fields with a Save (button {@code save}) and a Cancel button; Escape counts as Cancel. A non-null
     * {@code error} is shown at the top in red, then the {@code body} (may be empty), then the fields. {@code seconds}
     * is how long the form can be saved (see {@link Forms}). Two fields with the same key are refused (R30), because
     * the response holds one value per key.
     */
    record Form(String title, String body, List<FormField> fields, String error, int seconds) implements DialogView {

        public Form {
            fields = List.copyOf(fields);
            Set<String> keys = new HashSet<>();
            for (FormField field : fields) {
                if (!keys.add(field.key())) {
                    throw new IllegalArgumentException("Two form fields have the key " + field.key());
                }
            }
        }

        /** The same form again with the values entered (by key) as the fields' starting text, and an error line. */
        public Form withValues(Map<String, String> values, String error) {
            List<FormField> again = new ArrayList<>();
            for (FormField field : fields) {
                again.add(field.withInitial(values.getOrDefault(field.key(), field.initial())));
            }
            return new Form(title, body, again, error, seconds);
        }
    }

    /** Yes and No. Escape counts as No. */
    record Confirm(String title, String body) implements DialogView {
    }

    /**
     * One field of a {@link Form}. {@code key} uses only {@code [a-z0-9_]}. TEXT and NUMBER are text boxes (the
     * reader parses a number, and answers a bad one with an error and the form again); TOGGLE is an on/off button
     * whose {@code initial} is "true" or "false". A text box holds at most {@code maxLength} characters, 1 to 256,
     * and its starting text fits in it. All three are checked here (R30), so a bad field fails where it is built,
     * not inside Paper while the dialog is shown.
     */
    record FormField(String key, String label, String initial, int maxLength, Kind kind) {

        /** The longest text a box may hold: a chat line's 256 characters. */
        public static final int MAX_TEXT = 256;

        private static final Pattern KEY = Pattern.compile("[a-z0-9_]+");

        public enum Kind { TEXT, NUMBER, TOGGLE }

        public FormField {
            if (key == null || !KEY.matcher(key).matches()) {
                throw new IllegalArgumentException("A dialog input key uses only [a-z0-9_]: " + key);
            }
            if (initial == null) {
                initial = "";
            }
            if (kind != Kind.TOGGLE) {
                if (maxLength < 1 || maxLength > MAX_TEXT) {
                    throw new IllegalArgumentException("A text box holds 1 to " + MAX_TEXT + " characters: " + key);
                }
                if (initial.length() > maxLength) {
                    throw new IllegalArgumentException("The starting text of " + key + " is longer than its box");
                }
            }
        }

        /** This field with another starting text, cut to fit the box. */
        public FormField withInitial(String text) {
            String value = text == null ? "" : text;
            if (kind != Kind.TOGGLE && value.length() > maxLength) {
                value = value.substring(0, maxLength);
            }
            return new FormField(key, label, value, maxLength, kind);
        }
    }
}
