package com.mcmiddleearth.minigames.input;

import io.papermc.paper.event.player.PlayerCustomClickEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredListener;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Logger;

/**
 * R33: what a player types into a dialog (a free or number answer, a GeoGuessr guess, the question forms, the
 * multiple-choice toggles) reaches the server in Paper's {@link PlayerCustomClickEvent}, which any plugin can listen
 * to. MiniGames can't keep it from them, so once the server has loaded it names the other plugins that listen, in one
 * WARNING, for the operator to judge. MiniGames itself is left out: its answers come through Paper's click callbacks,
 * not through a listener of its own.
 */
public final class CustomClickListeners {

    private CustomClickListeners() {
    }

    /** The plugins other than {@code self} that listen to the event, by name, each once, in name order. */
    public static List<String> others(Plugin self) {
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (RegisteredListener listener : PlayerCustomClickEvent.getHandlerList().getRegisteredListeners()) {
            Plugin owner = listener.getPlugin();
            if (owner != null && owner != self) {
                names.add(owner.getName());
            }
        }
        return List.copyOf(names);
    }

    /** Logs the one WARNING when another plugin listens, and nothing when none does. */
    public static void warnAboutOthers(Plugin self, Logger log) {
        List<String> others = others(self);
        if (!others.isEmpty()) {
            log.warning("What players type into MiniGames dialogs (quiz answers, GeoGuessr guesses, question forms) "
                    + "reaches every plugin that listens to Paper's PlayerCustomClickEvent. These plugins listen to "
                    + "it: " + String.join(", ", others) + ".");
        }
    }
}
