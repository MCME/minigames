package com.mcmiddleearth.minigames.text;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

/**
 * The only bridge between the old {@code §} format and Adventure components. The old format stays in two places:
 * sign text saved in {@code restoreGeo.yml} and the cross-server broadcast that Velocity reads. Everything else is a
 * component. Never feed the result of {@link #toSection} to MiniMessage, which throws on {@code §}.
 */
public final class LegacyText {

    private LegacyText() {
    }

    /** Parses a {@code §} string into a component. */
    public static Component fromSection(String text) {
        return LegacyComponentSerializer.legacySection().deserialize(text);
    }

    /** Writes a component as a {@code §} string. Only named colours and decorations survive. */
    public static String toSection(Component component) {
        return LegacyComponentSerializer.legacySection().serialize(component);
    }
}
