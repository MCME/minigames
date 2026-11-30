package com.mcmiddleearth.minigames.core;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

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
    private final Supplier<Logger> logger;

    /** The logger is asked for only when something goes wrong: the plugin's, once it is loaded. */
    public SnapshotStore(Supplier<Logger> logger) {
        this.logger = logger;
    }

    /**
     * Work owed to the player with their snapshot, done just before it is restored, in the order it was added. It is
     * dropped, with a warning, when no snapshot is held for the player, as there is then nothing to restore it with.
     */
    public void oweBeforeRestore(UUID player, Consumer<Player> work) {
        if (held.containsKey(player)) {
            beforeRestore.computeIfAbsent(player, id -> new ArrayList<>()).add(work);
        } else {
            logger.get().warning("Work owed to the player " + player + " was dropped: no saved state is held for them.");
        }
    }

    /**
     * Records an armour piece a game takes off the player, as it is now, with their snapshot, so the restore gives it
     * back (R51). Only armour recorded here comes back with a snapshot. Nothing is recorded when no snapshot is held.
     */
    public void tookArmour(UUID player, EquipmentSlot slot, ItemStack item) {
        PlayerSnapshot snapshot = held.get(player);
        if (snapshot != null) {
            snapshot.took(slot, item);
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

    /**
     * Does the owed work, then puts the player back. Each piece of work runs on its own (M5): one that fails is
     * logged and the rest still run, and the player always gets their own state back. Nothing is thrown on, so the
     * join or the end that restores them goes on as well.
     */
    private void restoreNow(Player p) {
        owed.remove(p.getUniqueId());
        PlayerSnapshot snapshot = held.remove(p.getUniqueId());
        List<Consumer<Player>> work = beforeRestore.remove(p.getUniqueId());
        if (work != null) {
            for (Consumer<Player> owedWork : work) {
                try {
                    owedWork.accept(p);
                } catch (RuntimeException e) {
                    logger.get().log(Level.WARNING, "Work a game owed to " + p.getName()
                            + " failed; the rest of it is done and the player is put back all the same.", e);
                }
            }
        }
        if (snapshot != null) {
            snapshot.restore(p);
        }
    }
}
