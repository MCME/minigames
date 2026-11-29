package com.mcmiddleearth.minigames.input;

import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * What MiniGames last showed each player. Paper's {@code closeDialog()} closes WHATEVER dialog is open, and another
 * plugin's dialog is not ours to close, so a dialog is shown with an owner object and closed only through
 * {@link #closeIfOurs}. An entry is cleared when the player answers, when the owner closes it, and when they quit.
 */
public final class DialogTracker {

    private final Supplier<DialogPort> port;
    private final Map<UUID, Object> owners = new ConcurrentHashMap<>();

    public DialogTracker(Supplier<DialogPort> port) {
        this.port = port;
    }

    /** MiniGames showed the player a dialog owned by {@code owner}; it replaces whatever was recorded before. */
    public void shown(UUID player, Object owner) {
        owners.put(player, owner);
    }

    public void cleared(UUID player) {
        owners.remove(player);
    }

    public boolean isOurs(UUID player, Object owner) {
        return owners.get(player) == owner;
    }

    /** True while a MiniGames form or confirmation is open for the player. */
    public boolean hasOurForm(UUID player) {
        return owners.containsKey(player);
    }

    /** Closes the player's dialog if, and only if, the dialog shown last is the owner's. */
    public void closeIfOurs(Player p, Object owner) {
        if (owners.remove(p.getUniqueId(), owner)) {
            port.get().close(p);
        }
    }

    /**
     * Shows the view with {@code owner} recorded. The player's answer clears the record and is handed on, once; an
     * answer from a dialog that is no longer the owner's (replaced by another, closed, or the player quit) is dropped.
     */
    public void show(Player p, Object owner, DialogView view, Consumer<DialogResponse> onResponse) {
        UUID id = p.getUniqueId();
        shown(id, owner);
        port.get().show(p, view, response -> {
            if (owners.remove(id, owner)) {
                onResponse.accept(response);
            }
        });
    }
}
