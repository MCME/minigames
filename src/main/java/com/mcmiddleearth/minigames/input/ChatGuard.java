package com.mcmiddleearth.minigames.input;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps an answer out of public chat (R41). While a player has a quiz question or a GeoGuessr guess open, a line they
 * type in chat out of habit is cancelled before any other plugin sees it, and they get a private notice that points at
 * the button instead. The line is never taken as the answer. 2.6.3's Conversation swallowed such lines; a dialog
 * doesn't, so without this a guess would reach every player, chat plugins and Discord.
 *
 * <p>Paper posts the legacy {@code AsyncPlayerChatEvent} first and carries its cancelled state into
 * {@code AsyncChatEvent} ({@code ChatProcessor.process}, Paper 26.2), so both are cancelled at LOWEST: a legacy chat
 * plugin that skips cancelled lines never sees it. The events run off the main thread, so the open questions live in a
 * concurrent map, and the listeners touch nothing but that map and the player's chat.
 */
public final class ChatGuard implements Listener {

    private record Open(Object owner, Component notice) {
    }

    private final Map<UUID, Open> open = new ConcurrentHashMap<>();

    /** From now on the player's chat lines are held back with {@code notice}, until {@code owner} is released. */
    public void guard(UUID player, Object owner, Component notice) {
        open.put(player, new Open(owner, notice));
    }

    /** The owner's question or guess is over. Does nothing when another owner guards the player now. */
    public void release(UUID player, Object owner) {
        open.computeIfPresent(player, (id, current) -> current.owner() == owner ? null : current);
    }

    /** The player quit: nothing of theirs is open any more. */
    public void clear(UUID player) {
        open.remove(player);
    }

    public boolean isGuarded(UUID player) {
        return open.containsKey(player);
    }

    /** Deprecated in Paper (not for removal, and Bukkit doesn't nag about it), but legacy chat plugins still listen. */
    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.LOWEST)
    public void onLegacyChat(AsyncPlayerChatEvent event) {
        if (open.containsKey(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    /** The notice is sent here, once per line: Paper always posts this event, after the legacy one. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Open guarded = open.get(event.getPlayer().getUniqueId());
        if (guarded != null) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(guarded.notice());
        }
    }
}
