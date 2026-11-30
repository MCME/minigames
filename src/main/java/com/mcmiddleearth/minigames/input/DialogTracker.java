package com.mcmiddleearth.minigames.input;

import com.mcmiddleearth.minigames.text.Messages;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * What MiniGames last showed each player. Paper's {@code closeDialog()} closes WHATEVER dialog is open, and another
 * plugin's dialog is not ours to close, so a dialog is shown with an owner object and closed only through
 * {@link #closeIfOurs}. An entry is cleared when the player answers, when the owner closes it, when they quit, when
 * the dialog couldn't be shown, and when a form's time runs out ({@link #expire}).
 */
public final class DialogTracker {

    /** What a player is told when a dialog can't be shown, unless the caller says more. */
    public static final String SHOW_FAILED = "The dialog couldn't be shown.";

    private final Supplier<DialogPort> port;
    private final Messages messages;
    private final Supplier<Logger> log;
    private final Map<UUID, Object> owners = new ConcurrentHashMap<>();
    /** Forms whose time ran out while they may still be on screen: no longer open, but a click still says so. */
    private final Map<UUID, Object> expired = new ConcurrentHashMap<>();

    public DialogTracker(Supplier<DialogPort> port, Messages messages, Supplier<Logger> log) {
        this.port = port;
        this.messages = messages;
        this.log = log;
    }

    /** MiniGames showed the player a dialog owned by {@code owner}; it replaces whatever was recorded before. */
    public void shown(UUID player, Object owner) {
        expired.remove(player);
        owners.put(player, owner);
    }

    public void cleared(UUID player) {
        expired.remove(player);
        owners.remove(player);
    }

    /**
     * The owner's dialog has run out of time (R30). Its record is cleared, so {@link #hasOurForm} turns false even
     * when the client dropped the dialog without a word; but a click on that same dialog, if it is still on screen,
     * still reaches its callback once, which can tell the player it expired. Showing another dialog, a close and a
     * quit forget it. Does nothing when the dialog shown last isn't the owner's.
     */
    public void expire(UUID player, Object owner) {
        if (owners.remove(player, owner)) {
            expired.put(player, owner);
        }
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
        boolean open = owners.remove(p.getUniqueId(), owner);
        if (expired.remove(p.getUniqueId(), owner) || open) {
            port.get().close(p);
        }
    }

    /**
     * Shows the view with {@code owner} recorded. The player's answer clears the record and is handed on, once; an
     * answer from a dialog that is no longer the owner's (replaced by another, closed, or the player quit) is dropped.
     * Returns false when the dialog couldn't be shown; see the next method.
     */
    public boolean show(Player p, Object owner, DialogView view, Consumer<DialogResponse> onResponse) {
        return show(p, owner, view, SHOW_FAILED, onResponse);
    }

    /**
     * As above. If the port throws while showing (R30), the record is cleared, the player gets {@code failure} as an
     * error line, the server log gets one WARNING, and false is returned; {@code onResponse} never runs for this view.
     */
    public boolean show(Player p, Object owner, DialogView view, String failure, Consumer<DialogResponse> onResponse) {
        UUID id = p.getUniqueId();
        shown(id, owner);
        try {
            port.get().show(p, view, response -> {
                if (owners.remove(id, owner) || expired.remove(id, owner)) {
                    onResponse.accept(response);
                }
            });
            return true;
        } catch (RuntimeException e) {
            owners.remove(id, owner);
            log.get().log(Level.WARNING, "Could not show a dialog to " + p.getName() + ".", e);
            messages.sendError(p, failure);
            return false;
        }
    }
}
