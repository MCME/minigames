package com.mcmiddleearth.minigames.input;

import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** A DialogPort that builds nothing: it remembers what was shown and lets a test answer for the player. */
public final class FakeDialogPort implements DialogPort {

    public record Shown(UUID player, DialogView view) {
    }

    private final List<Shown> shown = new ArrayList<>();
    private final List<UUID> closed = new ArrayList<>();

    /** The callback of the last dialog shown to each player. close() keeps it, as Paper keeps callbacks until they expire. */
    private final Map<UUID, Consumer<DialogResponse>> callbacks = new HashMap<>();
    /** Every callback, by the view it was shown with, so a test can click an older dialog's button. */
    private final Map<DialogView, Consumer<DialogResponse>> byView = new java.util.IdentityHashMap<>();

    @Override
    public void show(Player p, DialogView view, Consumer<DialogResponse> onResponse) {
        shown.add(new Shown(p.getUniqueId(), view));
        callbacks.put(p.getUniqueId(), onResponse);
        byView.put(view, onResponse);
    }

    /** Answers from an earlier dialog: the callback that {@code view} was shown with runs. */
    public void respondTo(DialogView view, DialogResponse response) {
        Consumer<DialogResponse> callback = byView.get(view);
        if (callback == null) {
            throw new IllegalStateException("That view was never shown");
        }
        callback.accept(response);
    }

    @Override
    public void close(Player p) {
        closed.add(p.getUniqueId());
    }

    public List<Shown> shown() {
        return shown;
    }

    public List<UUID> closed() {
        return closed;
    }

    /** The view last shown to the player, or null. */
    public DialogView last(Player p) {
        for (int i = shown.size() - 1; i >= 0; i--) {
            if (shown.get(i).player().equals(p.getUniqueId())) {
                return shown.get(i).view();
            }
        }
        return null;
    }

    /** Answers for the player: the callback of the last dialog shown to them runs. It can run again, so a test can click twice. */
    public void respond(Player p, DialogResponse response) {
        Consumer<DialogResponse> callback = callbacks.get(p.getUniqueId());
        if (callback == null) {
            throw new IllegalStateException("No dialog was shown to " + p.getName());
        }
        callback.accept(response);
    }

    public void yes(Player p) {
        respond(p, new DialogResponse("yes", Map.of(), false));
    }

    public void no(Player p) {
        respond(p, new DialogResponse("no", Map.of(), false));
    }
}
