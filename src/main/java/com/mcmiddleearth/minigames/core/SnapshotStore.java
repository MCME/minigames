package com.mcmiddleearth.minigames.core;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The player snapshots of fix 1.16, in memory only and owned by the plugin. A snapshot is held from the moment a
 * player joins a game until it is restored, which removes it. One owed to a player who is offline at that moment
 * stays until their next join, or until the server stops. Main thread only; nothing here schedules a task.
 */
public final class SnapshotStore {

    private final Map<UUID, PlayerSnapshot> held = new HashMap<>();
    private final Set<UUID> owed = new HashSet<>();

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

    /** Puts back the display name and tab list name the player joined with, for a game that resets names mid-game. */
    public void restoreNames(Player p) {
        PlayerSnapshot snapshot = held.get(p.getUniqueId());
        if (snapshot != null) {
            snapshot.restoreNames(p);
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
        if (snapshot != null) {
            snapshot.restore(p);
        }
    }
}
