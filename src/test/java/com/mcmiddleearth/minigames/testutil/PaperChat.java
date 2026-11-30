package com.mcmiddleearth.minigames.testutil;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.chat.SignedMessage;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.plugin.Plugin;
import org.mockbukkit.mockbukkit.ServerMock;

import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;

/**
 * A chat line as Paper 26.2 handles it ({@code io.papermc.paper.adventure.ChatProcessor.process}, read in the dev
 * bundle's source): the legacy {@code AsyncPlayerChatEvent} is posted first, on an async thread, and its cancelled
 * state is carried into the {@code AsyncChatEvent} posted after it. MockBukkit's {@code PlayerMock.chat} fires them
 * separately, so tests use this instead.
 */
public final class PaperChat {

    /** What became of the line: was each event cancelled when its listeners were done. */
    public record Result(boolean legacyCancelled, boolean cancelled) {
    }

    /** A chat relay (DiscordSRV, a chat plugin) that skips cancelled lines: it records what it would pass on. */
    public static final class Relay implements Listener {
        public final List<String> legacy = new CopyOnWriteArrayList<>();
        public final List<String> modern = new CopyOnWriteArrayList<>();

        @SuppressWarnings("deprecation")
        @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
        public void onLegacy(AsyncPlayerChatEvent event) {
            legacy.add(event.getPlayer().getName() + ": " + event.getMessage());
        }

        @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
        public void onModern(AsyncChatEvent event) {
            modern.add(event.getPlayer().getName() + ": " + net.kyori.adventure.text.serializer.plain
                    .PlainTextComponentSerializer.plainText().serialize(event.message()));
        }
    }

    private PaperChat() {
    }

    /** Registers a relay for a stand-in plugin. */
    public static Relay relay(ServerMock server, Plugin owner) {
        Relay relay = new Relay();
        server.getPluginManager().registerEvents(relay, owner);
        return relay;
    }

    @SuppressWarnings("deprecation")
    public static Result chat(ServerMock server, Player player, String line) {
        AsyncPlayerChatEvent legacy = new AsyncPlayerChatEvent(true, player, line, new HashSet<>(Bukkit.getOnlinePlayers()));
        await(server, legacy);
        AsyncChatEvent modern = new AsyncChatEvent(true, player, new HashSet<>(Bukkit.getOnlinePlayers()),
                ChatRenderer.defaultRenderer(), Component.text(line), Component.text(line),
                SignedMessage.system(line, Component.text(line)));
        modern.setCancelled(legacy.isCancelled());
        await(server, modern);
        return new Result(legacy.isCancelled(), modern.isCancelled());
    }

    private static void await(ServerMock server, org.bukkit.event.Event event) {
        try {
            server.getScheduler().executeAsyncEvent(event).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        }
    }
}
