package com.mcmiddleearth.minigames.core;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/**
 * Marks the items a game hands out, so a player's snapshot can take them back wherever the player has put them.
 * An item is marked with the persistent data key {@code minigames:handout}.
 */
public final class HandedOutItems {

    private static final NamespacedKey KEY = new NamespacedKey("minigames", "handout");

    private HandedOutItems() {
    }

    /** Marks the item and returns it. */
    public static ItemStack mark(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(KEY, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public static boolean isMarked(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(KEY, PersistentDataType.BYTE);
    }
}
