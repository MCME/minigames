package com.mcmiddleearth.minigames.input;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.function.LongSupplier;

/**
 * Yes/no questions to a player (fix 1.12). The state of the action sits in the closures, not in fields of a shared
 * command object, so two staff members confirming at once each act on their own file.
 * <p>
 * A question is valid for {@link #LIFETIME}, and is answered once: after a click, or after the time is up, nothing
 * more happens. "No", Escape, the time running out and an expired click all end as 2.6.3's no/abandon did, through
 * {@code onNo}, and so does a question whose dialog couldn't be shown at all (after the tracker's error line). A player
 * who quit, a new question to the same player (which replaces the old dialog), and a plugin that has been disabled
 * since the question was shown (Paper keeps the callback) all end without a call.
 */
public final class Confirmations {

    /** How long a question can be answered. */
    public static final Duration LIFETIME = Duration.ofSeconds(60);

    private final MiniGamesPlugin plugin;
    private final LongSupplier nanoClock;

    public Confirmations(MiniGamesPlugin plugin) {
        this(plugin, System::nanoTime);
    }

    /** For tests: a clock that tells the expiry check what time it is, because the scheduler's ticks are not time. */
    Confirmations(MiniGamesPlugin plugin, LongSupplier nanoClock) {
        this.plugin = plugin;
        this.nanoClock = nanoClock;
    }

    /** Asks; on yes runs {@code onYes}. No and a timeout do nothing. */
    public void ask(Player p, String question, Runnable onYes) {
        ask(p, question, new String[0], onYes, () -> { });
    }

    /** Asks; on yes runs {@code onYes}, on no, Escape or a timeout runs {@code onNo}. */
    public void ask(Player p, String question, Runnable onYes, Runnable onNo) {
        ask(p, question, new String[0], onYes, onNo);
    }

    /**
     * As above, and a yes is only acted on if the player still has every one of {@code permissions} when they click:
     * a player who lost the permission in between gets the usual refusal instead.
     */
    public void ask(Player p, String question, String[] permissions, Runnable onYes, Runnable onNo) {
        Pending pending = new Pending(nanoClock.getAsLong());
        DialogTracker tracker = plugin.dialogTracker();
        boolean shown = tracker.show(p, pending, new DialogView.Confirm("Confirm", question), response -> {
            if (!plugin.isEnabled() || !p.isOnline() || !pending.claim()) {
                return;
            }
            boolean yes = "yes".equals(response.button()) && !response.cancelled();
            if (!yes || nanoClock.getAsLong() - pending.askedAt > LIFETIME.toNanos()) {
                onNo.run();
                return;
            }
            for (String permission : permissions) {
                if (!p.hasPermission(permission)) {
                    plugin.messages().sendError(p, "You don't have permission to run this command.");
                    return;
                }
            }
            onYes.run();
        });
        if (!shown) {
            // The tracker told the player the dialog couldn't be shown. The question can't be answered now, so it ends
            // as an unanswered one did in 2.6.3: through onNo, once, and no timeout follows.
            if (pending.claim()) {
                onNo.run();
            }
            return;
        }
        // The dialog's own click lifetime is 60 s too, but Paper only evicts expired callbacks every 100 ticks, and a
        // question nobody answers should close and say so, as 2.6.3's timeout did.
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (plugin.isEnabled() && tracker.isOurs(p.getUniqueId(), pending) && pending.claim()) {
                tracker.closeIfOurs(p, pending);
                onNo.run();
            }
        }, LIFETIME.toSeconds() * 20L);
    }

    /** One question: answered or timed out exactly once. */
    private static final class Pending {
        final long askedAt;
        private boolean used;

        Pending(long askedAt) {
            this.askedAt = askedAt;
        }

        /** True for the first caller only. Everything runs on the main thread. */
        boolean claim() {
            if (used) {
                return false;
            }
            used = true;
            return true;
        }
    }
}
