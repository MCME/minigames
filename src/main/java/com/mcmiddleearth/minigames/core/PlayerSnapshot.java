package com.mcmiddleearth.minigames.core;

import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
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
 * @param displayName   the chat display name the player joined with (a nickname from another plugin), or null. Only
 *                      {@link #restoreNames} puts it back, never {@link #restore} (R39)
 * @param playerListName the tab list name the player joined with, or null; the same rule
 */
public record PlayerSnapshot(UUID player, GameMode gameMode, boolean allowFlight, boolean flying,
                             ItemStack[] armour, Map<Integer, ItemStack> slots, Collection<PotionEffect> effects,
                             boolean glowing, boolean invisible, boolean silent, Location compassTarget,
                             Component displayName, Component playerListName) {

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
                p.isGlowing(), p.isInvisible(), p.isSilent(), compass == null ? null : compass.clone(),
                p.displayName(), p.playerListName());
    }

    /**
     * Puts the player back as recorded. Effects the snapshot did not record are cleared first. No item is ever
     * destroyed (R36): marked items are taken back, and any other item in a slot the snapshot puts back either is
     * the recorded item (it stays, with its wear) or moves into the inventory, or to the player's feet when full.
     * The names are left as they are (R39): a nickname or rank prefix another plugin set during the game stays. A
     * game that resets names puts the recorded ones back itself with {@link #restoreNames}.
     */
    public void restore(Player p) {
        for (PotionEffect active : new ArrayList<>(p.getActivePotionEffects())) {
            p.removePotionEffect(active.getType());
        }
        for (PotionEffect effect : effects) {
            p.addPotionEffect(effect);
        }
        PlayerInventory inventory = p.getInventory();
        removeHandedOutItems(p, inventory);
        // R36: a restore never destroys an item. What the player has in a slot the snapshot puts back is kept: the
        // same item stays where it is (worn down or not), and any other item moves into the inventory.
        List<ItemStack> displaced = new ArrayList<>();
        ItemStack[] wornNow = inventory.getArmorContents();
        ItemStack[] wear = new ItemStack[armour.length];
        for (int i = 0; i < armour.length; i++) {
            wear[i] = putBack(wornNow[i], armour[i], displaced);
        }
        inventory.setArmorContents(wear);
        for (Map.Entry<Integer, ItemStack> slot : slots.entrySet()) {
            inventory.setItem(slot.getKey(), putBack(inventory.getItem(slot.getKey()), slot.getValue(), displaced));
        }
        for (ItemStack item : displaced) {
            giveBack(p, inventory, item);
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

    /**
     * Puts the display name and the tab list name back as recorded, for a game that resets names at the end of a
     * round, where 2.6.3 wiped them (Hide and Seek and Manhunt). A name that was not recorded is left alone.
     */
    public void restoreNames(Player p) {
        if (displayName != null) {
            p.displayName(displayName);
        }
        if (playerListName != null) {
            p.playerListName(playerListName);
        }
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

    /**
     * The item for a slot the snapshot puts back. When the player has the recorded item there, it stays as it is,
     * so its wear is kept and nothing is duplicated. Otherwise the recorded item goes in, and what the player had
     * there (marked items are already gone) is added to {@code displaced}.
     */
    private static ItemStack putBack(ItemStack now, ItemStack recorded, List<ItemStack> displaced) {
        if (sameItem(now, recorded)) {
            return isEmpty(now) ? null : now;
        }
        if (!isEmpty(now)) {
            displaced.add(now.clone());
        }
        return copy(recorded);
    }

    /** Equal apart from wear: same amount, and similar once both have no damage. */
    private static boolean sameItem(ItemStack a, ItemStack b) {
        if (isEmpty(a) || isEmpty(b)) {
            return isEmpty(a) && isEmpty(b);
        }
        return a.getAmount() == b.getAmount() && withoutDamage(a).isSimilar(withoutDamage(b));
    }

    private static ItemStack withoutDamage(ItemStack item) {
        ItemStack clean = item.clone();
        if (clean.hasItemMeta() && clean.getItemMeta() instanceof Damageable damageable && damageable.hasDamage()) {
            damageable.setDamage(0);
            clean.setItemMeta(damageable);
        }
        return clean;
    }

    /**
     * Puts a displaced item into the player's storage, stacking first, but never into a slot the snapshot owns.
     * What doesn't fit is dropped at the player's feet.
     */
    private void giveBack(Player p, PlayerInventory inventory, ItemStack item) {
        int size = inventory.getStorageContents().length;
        int left = item.getAmount();
        for (int i = 0; i < size && left > 0; i++) {
            ItemStack there = inventory.getItem(i);
            if (!slots.containsKey(i) && !isEmpty(there) && there.isSimilar(item)
                    && there.getAmount() < there.getMaxStackSize()) {
                int moved = Math.min(left, there.getMaxStackSize() - there.getAmount());
                there.setAmount(there.getAmount() + moved);
                inventory.setItem(i, there);
                left -= moved;
            }
        }
        for (int i = 0; i < size && left > 0; i++) {
            if (!slots.containsKey(i) && isEmpty(inventory.getItem(i))) {
                ItemStack part = item.clone();
                part.setAmount(Math.min(left, item.getMaxStackSize()));
                inventory.setItem(i, part);
                left -= part.getAmount();
            }
        }
        if (left > 0) {
            ItemStack rest = item.clone();
            rest.setAmount(left);
            p.getWorld().dropItem(p.getLocation(), rest);
        }
    }

    private static boolean isEmpty(ItemStack item) {
        return item == null || item.getType().isAir() || item.getAmount() <= 0;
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
