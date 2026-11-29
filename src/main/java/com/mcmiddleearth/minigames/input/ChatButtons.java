package com.mcmiddleearth.minigames.input;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.function.Consumer;

/** A button in chat: a click runs a callback for the player who clicked. For small choices that need no dialog. */
public final class ChatButtons {

    /** For {@link #button(Plugin, String, Duration, int, Consumer)}: the button works until its lifetime ends. */
    public static final int UNLIMITED_USES = ClickCallback.UNLIMITED_USES;

    private ChatButtons() {
    }

    /** {@code [label]}, clickable once within {@code lifetime}. See the next method. */
    public static Component button(Plugin plugin, String label, Duration lifetime, Consumer<Player> onClick) {
        return button(plugin, label, lifetime, 1, onClick);
    }

    /**
     * {@code [label]}, clickable {@code uses} times within {@code lifetime}. The callback runs only for a player, and
     * only while {@code plugin} is enabled: Paper keeps chat callbacks after a disable (R30). The caller's
     * {@code onClick} still re-reads its own state, because Paper drops expired callbacks only every few seconds.
     */
    public static Component button(Plugin plugin, String label, Duration lifetime, int uses, Consumer<Player> onClick) {
        ClickCallback<Audience> callback = audience -> {
            if (plugin.isEnabled() && audience instanceof Player player) {
                onClick.accept(player);
            }
        };
        ClickCallback.Options options = ClickCallback.Options.builder().uses(uses).lifetime(lifetime).build();
        return Component.text("[" + label + "]", NamedTextColor.YELLOW)
                .decorate(TextDecoration.UNDERLINED)
                .clickEvent(ClickEvent.callback(callback, options));
    }
}
