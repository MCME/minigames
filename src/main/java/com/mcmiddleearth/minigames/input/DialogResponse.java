package com.mcmiddleearth.minigames.input;

import java.util.Map;

/**
 * What a player answered. {@code button} names the button that was clicked (see {@link DialogView}), {@code values}
 * holds the inputs by key, and {@code cancelled} is true for Escape and for the Cancel and No buttons.
 */
public record DialogResponse(String button, Map<String, String> values, boolean cancelled) {

    public DialogResponse {
        values = Map.copyOf(values);
    }

    public static DialogResponse cancel() {
        return new DialogResponse("cancel", Map.of(), true);
    }
}
