package com.mcmiddleearth.minigames.core;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What a game may change about a player, as the player was when they joined it (fix 1.16). Every item is a deep
 * clone, so neither the game nor the player's later inventory changes touch it.
 *
 * <p>The off-hand is not recorded: no 2.6.3 game changes it.
 *
 * @param armour        the four armour slots in {@link PlayerInventory#getArmorContents()} order (boots to helmet),
 *                      with null for an empty slot
 * @param slots         the declared inventory slots, null for an empty one
 * @param compassTarget where the player's compasses pointed (a race points them at its checkpoints), or null when
 *                      the server had none for the player, which restores the world's spawn, the compass default
 */
public record PlayerSnapshot(UUID player, GameMode gameMode, boolean allowFlight, boolean flying,
                             ItemStack[] armour, Map<Integer, ItemStack> slots, Collection<PotionEffect> effects,
                             boolean glowing, boolean invisible, boolean silent, Location compassTarget) {

    /** Records the player's state, with the given inventory slots. */
    public static PlayerSnapshot take(Player p, Set<Integer> slots) {
        PlayerInventory inventory = p.getInventory();
        Map<Integer, ItemStack> kept = new HashMap<>();
        for (int slot : slots) {
            kept.put(slot, copy(inventory.getItem(slot)));
        }
        Location compass = p.getCompassTarget();
        return new PlayerSnapshot(p.getUniqueId(), p.getGameMode(), p.getAllowFlight(), p.isFlying(),
                copyAll(inventory.getArmorContents()), kept, List.copyOf(p.getActivePotionEffects()),
                p.isGlowing(), p.isInvisible(), p.isSilent(), compass == null ? null : compass.clone());
    }

    /** Puts the player back as recorded. Effects the snapshot did not record are cleared first. */
    public void restore(Player p) {
        for (PotionEffect active : new ArrayList<>(p.getActivePotionEffects())) {
            p.removePotionEffect(active.getType());
        }
        for (PotionEffect effect : effects) {
            p.addPotionEffect(effect);
        }
        PlayerInventory inventory = p.getInventory();
        removeHandedOutItems(p, inventory);
        inventory.setArmorContents(copyAll(armour));
        for (Map.Entry<Integer, ItemStack> slot : slots.entrySet()) {
            inventory.setItem(slot.getKey(), copy(slot.getValue()));
        }
        p.setGlowing(glowing);
        p.setInvisible(invisible);
        p.setSilent(silent);
        p.setCompassTarget(compassTarget != null ? compassTarget.clone() : p.getWorld().getSpawnLocation());
        p.setGameMode(gameMode);
        // flight last: a game mode change can reset it
        p.setAllowFlight(allowFlight);
        p.setFlying(flying && allowFlight);
    }

    /** Takes every item a game marked out of the whole inventory, armour and off-hand included, and the cursor. */
    private static void removeHandedOutItems(Player p, PlayerInventory inventory) {
        ItemStack[] contents = inventory.getContents();
        for (int slot = 0; slot < contents.length; slot++) {
            if (HandedOutItems.isMarked(contents[slot])) {
                inventory.setItem(slot, null);
            }
        }
        if (HandedOutItems.isMarked(p.getItemOnCursor())) {
            p.setItemOnCursor(null);
        }
    }

    private static ItemStack copy(ItemStack item) {
        return item == null ? null : item.clone();
    }

    private static ItemStack[] copyAll(ItemStack[] items) {
        ItemStack[] copy = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) {
            copy[i] = copy(items[i]);
        }
        return copy;
    }
}
