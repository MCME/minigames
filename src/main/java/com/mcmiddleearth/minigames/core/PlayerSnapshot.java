package com.mcmiddleearth.minigames.core;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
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
 * What a game may change about a player, as the player was when they joined it (fix 1.16), and the armour the game
 * took off them, as each piece was when it was taken. Every item is a deep clone, so neither the game nor the player's
 * later inventory changes touch it.
 *
 * <p>Armour is not recorded at join (R51): a restore puts back only a piece the game took, recorded with
 * {@link #took}, and leaves every other armour slot as the player has it, so armour the player stored elsewhere
 * during the game never comes back a second time. Race records the elytra it takes off the chest. The pieces a game
 * holds while it runs (Race's helmet, Werewolf's helmet under the skull, Manhunt's armour under the leather) are
 * given back by the game itself, as they were when taken. Quiz, Hide and Seek and GeoGuessr take no armour.
 *
 * <p>The off-hand is not recorded: no 2.6.3 game changes it. Nor are the display name and the tab list name: no game
 * changes them in 3.0 (R44), and putting them back would undo a nickname or prefix another plugin set during the
 * game (R39).
 *
 * @param armour        the armour the game took, in {@link PlayerInventory#getArmorContents()} order (boots to
 *                      helmet), each piece as it was when taken, with null for a slot it took nothing from
 * @param slots         the declared inventory slots, null for an empty one
 * @param compassTarget where the player's compasses pointed (a race points them at its checkpoints), or null when
 *                      the server had none for the player, which restores the world's spawn, the compass default; the
 *                      spawn is restored too when the target's world is no longer loaded
 */
public record PlayerSnapshot(UUID player, GameMode gameMode, boolean allowFlight, boolean flying,
                             ItemStack[] armour, Map<Integer, ItemStack> slots, Collection<PotionEffect> effects,
                             boolean glowing, boolean invisible, boolean silent, Location compassTarget) {

    /** Records the player's state, with the given inventory slots. No armour is recorded yet: see {@link #took}. */
    public static PlayerSnapshot take(Player p, Set<Integer> slots) {
        PlayerInventory inventory = p.getInventory();
        Map<Integer, ItemStack> kept = new HashMap<>();
        for (int slot : slots) {
            kept.put(slot, copy(inventory.getItem(slot)));
        }
        Location compass = p.getCompassTarget();
        return new PlayerSnapshot(p.getUniqueId(), p.getGameMode(), p.getAllowFlight(), p.isFlying(),
                new ItemStack[inventory.getArmorContents().length], kept, List.copyOf(p.getActivePotionEffects()),
                p.isGlowing(), p.isInvisible(), p.isSilent(), compass == null ? null : compass.clone());
    }

    /**
     * Records an armour piece the game takes off the player, as it is now, so the restore gives it back (R51). The
     * first piece taken from a slot is the one kept; an empty slot records nothing.
     */
    public void took(EquipmentSlot slot, ItemStack item) {
        int index = armourIndex(slot);
        if (armour[index] == null && !isEmpty(item)) {
            armour[index] = item.clone();
        }
    }

    /** The slot's place in {@link PlayerInventory#getArmorContents()}. */
    private static int armourIndex(EquipmentSlot slot) {
        return switch (slot) {
            case FEET -> 0;
            case LEGS -> 1;
            case CHEST -> 2;
            case HEAD -> 3;
            default -> throw new IllegalArgumentException("Not an armour slot: " + slot);
        };
    }

    /**
     * Puts the player back as recorded. Effects the snapshot did not record are cleared first. No item is ever
     * destroyed (R36): marked items are taken back, and any other item in a slot the snapshot puts back either is
     * the recorded item (it stays, with its wear) or moves into the inventory, or to the player's feet when full.
     * Only the armour slots the game took are put back (R51); the others stay as the player has them. The names are
     * left as they are (R39, R44).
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
        ItemStack[] wear = inventory.getArmorContents();
        for (int i = 0; i < armour.length; i++) {
            // a slot the game took nothing from stays as the player has it now (R51)
            if (armour[i] != null) {
                wear[i] = putBack(wear[i], armour[i], displaced);
            }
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
        p.setGameMode(gameMode);
        // flight after the game mode: a game mode change can reset it
        p.setAllowFlight(allowFlight);
        p.setFlying(flying && allowFlight);
        // the compass last (R35 e), so a throw here leaves nothing else half restored; a target in a world that is
        // no longer loaded (a race world Multiverse unloaded) points at the spawn, the compass default, instead
        p.setCompassTarget(compassTarget != null && compassTarget.isWorldLoaded() ? compassTarget.clone()
                : p.getWorld().getSpawnLocation());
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
}
