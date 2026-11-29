package com.mcmiddleearth.minigames.core;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The player snapshots of fix 1.16, in memory only and owned by the plugin. A snapshot is held from the moment a
 * player joins a game until it is restored, which removes it. One owed to a player who is offline at that moment
 * stays until their next join, or until the server stops. A game that lets go of an offline player can attach work
 * to the owed snapshot, done just before it is restored: giving back an item the game still held, or showing the
 * player on Dynmap again (R35 f, g). Main thread only; nothing here schedules a task.
 */
public final class SnapshotStore {

    private final Map<UUID, PlayerSnapshot> held = new HashMap<>();
    private final Set<UUID> owed = new HashSet<>();
    private final Map<UUID, List<Consumer<Player>>> beforeRestore = new HashMap<>();

    /**
     * Work owed to the player with their snapshot, done just before it is restored, in the order it was added. It is
     * dropped when no snapshot is held for the player, as there is then nothing to restore it with.
     */
    public void oweBeforeRestore(UUID player, Consumer<Player> work) {
        if (held.containsKey(player)) {
            beforeRestore.computeIfAbsent(player, id -> new ArrayList<>()).add(work);
        }
    }

    /** Records the player's state, unless a snapshot is already held for them. */
    public void take(Player p, Set<Integer> slots) {
        if (!held.containsKey(p.getUniqueId())) {
            held.put(p.getUniqueId(), PlayerSnapshot.take(p, slots));
        }
    }

    /** Restores the player now when they are online, otherwise keeps the snapshot until they join. */
    public void restoreOrOwe(UUID player) {
        if (!held.containsKey(player)) {
            return;
        }
        Player online = Bukkit.getPlayer(player);
        if (online != null && online.isOnline()) {
            restoreNow(online);
        } else {
            owed.add(player);
        }
    }

    /** Restores a snapshot owed to the player, once. A snapshot of a game they are still in is not touched. */
    public void onJoin(Player p) {
        if (owed.remove(p.getUniqueId())) {
            restoreNow(p);
        }
    }

    /** Restores every held snapshot whose player is online. Used when the server stops. */
    public void restoreAllOnline() {
        for (UUID id : new HashSet<>(held.keySet())) {
            Player online = Bukkit.getPlayer(id);
            if (online != null && online.isOnline()) {
                restoreNow(online);
            }
        }
    }

    private void restoreNow(Player p) {
        owed.remove(p.getUniqueId());
        PlayerSnapshot snapshot = held.remove(p.getUniqueId());
        List<Consumer<Player>> work = beforeRestore.remove(p.getUniqueId());
        try {
            if (work != null) {
                for (Consumer<Player> owedWork : work) {
                    owedWork.accept(p);
                }
            }
        } finally {
            // work that fails never keeps the player from getting their own state back
            if (snapshot != null) {
                snapshot.restore(p);
            }
        }
    }
}
