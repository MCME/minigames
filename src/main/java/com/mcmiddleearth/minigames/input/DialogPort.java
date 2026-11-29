package com.mcmiddleearth.minigames.input;

import org.bukkit.entity.Player;

import java.util.function.Consumer;

/**
 * The seam between MiniGames and Paper's dialogs. Everything that asks a player for input describes the screen as a
 * {@link DialogView} and gets a {@link DialogResponse} back, so tests never build a Paper dialog (MockBukkit can't).
 * {@link PaperDialogPort} is the one implementation that touches Paper's dialog classes.
 */
public interface DialogPort {

    /**
     * Shows the view to the player. {@code onResponse} runs on the main thread when the player clicks a button of
     * the dialog or presses Escape. Paper keeps the callback after the plugin is disabled, so the callback must check
     * {@code plugin.isEnabled()} itself.
     */
    void show(Player p, DialogView view, Consumer<DialogResponse> onResponse);

    /** Closes whatever dialog the player has open. Callers go through {@link DialogTracker#closeIfOurs}. */
    void close(Player p);
}
