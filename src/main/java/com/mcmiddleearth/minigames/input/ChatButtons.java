package com.mcmiddleearth.minigames.input;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.function.Consumer;

/** A button in chat: a click runs a callback for the player who clicked. For small choices that need no dialog. */
public final class ChatButtons {

    private ChatButtons() {
    }

    /**
     * {@code [label]}, clickable, and valid for {@code lifetime}. The callback works for one click only, and runs
     * only for a player. The caller's {@code onClick} must check {@code plugin.isEnabled()}, because Paper keeps
     * chat callbacks after a disable.
     */
    public static Component button(String label, Duration lifetime, Consumer<Player> onClick) {
        ClickCallback<Audience> callback = audience -> {
            if (audience instanceof Player player) {
                onClick.accept(player);
            }
        };
        ClickCallback.Options options = ClickCallback.Options.builder().uses(1).lifetime(lifetime).build();
        return Component.text("[" + label + "]", NamedTextColor.YELLOW)
                .decorate(TextDecoration.UNDERLINED)
                .clickEvent(ClickEvent.callback(callback, options));
    }
}
