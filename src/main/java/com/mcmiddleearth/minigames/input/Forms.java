package com.mcmiddleearth.minigames.input;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Forms (spec §5.2): one dialog with several fields, a Save and a Cancel button, in place of 2.6.3's chat
 * conversations of six to ten steps. Escape counts as Cancel.
 * <p>
 * A Save goes to the caller, which acts on the values or answers with an error line; then the form comes back with the
 * values entered and that line, and with a fresh {@link #LIFETIME}, as every input restarted 2.6.3's 600-second timer.
 * <p>
 * A form can be saved for {@link #LIFETIME}. At the end of it the record of the open form is dropped (R30), so the
 * busy rule can't stay on for good when the client dropped the dialog. A click on a form after that, while it is still
 * on screen, does nothing but tell the player the form has expired. A click is answered once; nothing runs for a
 * player who quit, for a form another dialog has replaced, or after the plugin was disabled (Paper keeps callbacks).
 */
public final class Forms {

    /** How long a form can be saved: 2.6.3's conversation timeout. */
    public static final Duration LIFETIME = Duration.ofSeconds(600);

    /** What a click on a form after its lifetime says. */
    public static final String EXPIRED = "This form has expired. Nothing was saved.";

    /** What a Save does with the values. */
    @FunctionalInterface
    public interface OnSave {
        /**
         * Acts on the response. Returns null when it is done (it told the player itself), or an error line, and then
         * the form comes back with the values entered. Re-check the permission and the game state here.
         */
        String save(Player p, DialogResponse response);
    }

    private final MiniGamesPlugin plugin;
    private final LongSupplier nanoClock;

    public Forms(MiniGamesPlugin plugin) {
        this(plugin, System::nanoTime);
    }

    /** For tests: a clock for the expiry check, because the scheduler's ticks aren't time. */
    Forms(MiniGamesPlugin plugin, LongSupplier nanoClock) {
        this.plugin = plugin;
        this.nanoClock = nanoClock;
    }

    /** Shows the form for {@code form.seconds()}. Cancel and Escape run {@code onCancel}. */
    public void show(Player p, DialogView.Form form, OnSave onSave, Consumer<Player> onCancel) {
        UUID id = p.getUniqueId();
        Duration lifetime = Duration.ofSeconds(form.seconds());
        Showing showing = new Showing(nanoClock.getAsLong());
        DialogTracker tracker = plugin.dialogTracker();
        boolean shown = tracker.show(p, showing, form, response -> {
            Player now = plugin.getServer().getPlayer(id);
            if (!plugin.isEnabled() || now == null || !showing.claim()) {
                return;
            }
            if (showing.expired || nanoClock.getAsLong() - showing.shownAt > lifetime.toNanos()) {
                plugin.messages().sendError(now, EXPIRED);
                return;
            }
            if (response.cancelled()) {
                onCancel.accept(now);
                return;
            }
            String error = onSave.save(now, response);
            if (error != null) {
                show(now, form.withValues(response.values(), error), onSave, onCancel);
            }
        });
        if (shown) {
            showing.timer = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                showing.expired = true;
                if (plugin.isEnabled()) {
                    tracker.expire(id, showing);
                }
            }, lifetime.toSeconds() * 20L);
        }
    }

    /** One showing of a form: its owner in the tracker, answered once. Everything runs on the main thread. */
    private static final class Showing {
        final long shownAt;
        boolean expired;
        BukkitTask timer;
        private boolean used;

        Showing(long shownAt) {
            this.shownAt = shownAt;
        }

        boolean claim() {
            if (used) {
                return false;
            }
            used = true;
            if (timer != null) {
                timer.cancel();
            }
            return true;
        }
    }
}
