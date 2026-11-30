package com.mcmiddleearth.minigames.core;

import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Owns the listeners and tasks of one game, so they die with it. Main thread only.
 *
 * <p>Nothing is scheduled or registered once the lifecycle is closed or its plugin is disabled (Paper clears
 * {@code isEnabled} before {@code onDisable}, and scheduling then throws). In those cases {@link #later} and
 * {@link #repeat} return {@code null}, so callers must cope with a null handle, and {@link #listen} does nothing.
 * Each of these logs once.
 */
public final class GameLifecycle {

    private final Plugin plugin;
    private final List<Listener> listeners = new ArrayList<>();
    private final List<BukkitTask> tasks = new ArrayList<>();
    private boolean closed;
    private boolean refusalLogged;

    public GameLifecycle(Plugin plugin) {
        this.plugin = plugin;
    }

    public void listen(Listener listener) {
        if (!canSchedule()) {
            return;
        }
        listeners.add(listener);
        plugin.getServer().getPluginManager().registerEvents(listener, plugin);
    }

    /** Runs the task after the delay, which is raised to at least 1 tick. Returns null when nothing was scheduled. */
    public BukkitTask later(Runnable runnable, long delayTicks) {
        if (!canSchedule()) {
            return null;
        }
        AtomicReference<BukkitTask> self = new AtomicReference<>();
        BukkitTask task = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            tasks.remove(self.get());
            runnable.run();
        }, Math.max(1L, delayTicks));
        self.set(task);
        tasks.add(task);
        return task;
    }

    /** Repeats the task until cancelled or closed. Returns null when nothing was scheduled. */
    public BukkitTask repeat(Runnable runnable, long delayTicks, long periodTicks) {
        if (!canSchedule()) {
            return null;
        }
        BukkitTask task = plugin.getServer().getScheduler()
                .runTaskTimer(plugin, runnable, Math.max(1L, delayTicks), Math.max(1L, periodTicks));
        tasks.add(task);
        return task;
    }

    /** Unregisters every listener and cancels every task. Safe to call again. */
    public void close() {
        closed = true;
        for (Listener listener : listeners) {
            HandlerList.unregisterAll(listener);
        }
        listeners.clear();
        for (BukkitTask task : new ArrayList<>(tasks)) {
            task.cancel();
        }
        tasks.clear();
    }

    /** The number of tasks still waiting or repeating. */
    public int openTasks() {
        return tasks.size();
    }

    private boolean canSchedule() {
        if (closed) {
            return false;
        }
        if (!plugin.isEnabled()) {
            if (!refusalLogged) {
                refusalLogged = true;
                plugin.getLogger().info("Not scheduling game tasks: the plugin is disabled.");
            }
            return false;
        }
        return true;
    }
}
