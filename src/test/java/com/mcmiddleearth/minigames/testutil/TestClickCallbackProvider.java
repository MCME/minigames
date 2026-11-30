package com.mcmiddleearth.minigames.testutil;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Test-only Adventure ClickCallback provider, registered through
 * META-INF/services/net.kyori.adventure.text.event.ClickCallback$Provider in src/test/resources.
 * Adventure resolves it once per JVM. Tests click with {@link #click(ClickEvent, Audience)}.
 */
public final class TestClickCallbackProvider implements ClickCallback.Provider {

    private static final String PREFIX = "/test-callback ";
    private static final Map<String, ClickCallback<Audience>> CALLBACKS = new ConcurrentHashMap<>();

    @Override
    public ClickEvent<?> create(ClickCallback<Audience> callback, ClickCallback.Options options) {
        String id = UUID.randomUUID().toString();
        CALLBACKS.put(id, callback);
        return ClickEvent.runCommand(PREFIX + id);
    }

    /** Simulates the client clicking: resolves the id in the payload and runs the callback. */
    public static boolean click(ClickEvent<?> event, Audience clicker) {
        if (!(event.payload() instanceof ClickEvent.Payload.Text text) || !text.value().startsWith(PREFIX)) {
            return false;
        }
        ClickCallback<Audience> callback = CALLBACKS.get(text.value().substring(PREFIX.length()));
        if (callback == null) {
            return false;
        }
        callback.accept(clicker);
        return true;
    }
}
