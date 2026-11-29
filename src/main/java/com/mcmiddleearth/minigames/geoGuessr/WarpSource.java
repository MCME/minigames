package com.mcmiddleearth.minigames.geoGuessr;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * Reads the public warps of a world from the YAML files MCME-Warps writes (fix #74). MCME-Warps-Paper links the
 * proxy's warp folder for this server into its own plugin folder, so the walk follows links. The old MyWarp
 * database is gone.
 */
public final class WarpSource {

    private final Plugin plugin;

    public WarpSource(Plugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Reads the folder on the async scheduler. The future completes with the public warps whose location is in
     * {@code worldName}; a missing folder gives an empty list. It completes on the async thread, so a caller that
     * touches the game hops back to the main thread.
     */
    public CompletableFuture<List<WarpPoint>> load(Path folder, String worldName) {
        CompletableFuture<List<WarpPoint>> future = new CompletableFuture<>();
        try {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    future.complete(read(folder, worldName));
                } catch (Throwable t) {
                    future.completeExceptionally(t);
                }
            });
        } catch (RuntimeException e) {
            future.completeExceptionally(e);
        }
        return future;
    }

    private List<WarpPoint> read(Path folder, String worldName) {
        List<WarpPoint> warps = new ArrayList<>();
        if (!Files.isDirectory(folder)) {
            return warps;
        }
        List<Path> files;
        try (Stream<Path> walk = Files.walk(folder, FileVisitOption.FOLLOW_LINKS)) {
            files = walk.filter(p -> p.getFileName().toString().endsWith(".yml") && Files.isRegularFile(p))
                    .sorted().toList();
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().warning("GeoGuessr could not read the warp folder " + folder + ": " + e);
            return warps;
        }
        int failed = 0;
        String firstFailed = null;
        for (Path file : files) {
            try {
                WarpPoint warp = parse(file, worldName);
                if (warp != null) {
                    warps.add(warp);
                }
            } catch (Exception e) {
                failed++;
                if (firstFailed == null) {
                    firstFailed = file.getFileName().toString();
                }
            }
        }
        if (failed > 0) {
            plugin.getLogger().warning("GeoGuessr skipped " + failed + " warp file(s) it could not read; the first was "
                    + firstFailed + ".");
        }
        return warps;
    }

    /** The warp in the file, or null when it is not a public warp of this world. Throws when the file is no warp. */
    private WarpPoint parse(Path file, String worldName) throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(Files.readString(file));
        String name = yaml.getString("name");
        String type = yaml.getString("type");
        ConfigurationSection location = yaml.getConfigurationSection("location");
        if (name == null || type == null || location == null || !location.isString("world")
                || !location.isDouble("x") && !location.isInt("x")
                || !location.isDouble("y") && !location.isInt("y")
                || !location.isDouble("z") && !location.isInt("z")) {
            throw new IllegalArgumentException("not a warp file");
        }
        if (!type.strip().equalsIgnoreCase("PUBLIC") || !worldName.equals(location.getString("world"))) {
            return null;
        }
        return new WarpPoint(name, location.getDouble("x"), location.getDouble("y"), location.getDouble("z"));
    }
}
