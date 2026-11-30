package com.mcmiddleearth.minigames.geoGuessr;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;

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

    /** A file or folder that could not be read, and why. */
    private record Failure(Path path, String cause) {
    }

    /**
     * Every warp file under the folder, links followed. A file or folder the walk can't read (an unreadable folder,
     * a link that loops back up the tree) is noted and skipped, and the walk goes on (R35 h): the whole read no
     * longer comes back empty for one bad entry. A broken link is no file, and is passed over as before.
     */
    private List<WarpPoint> read(Path folder, String worldName) {
        List<WarpPoint> warps = new ArrayList<>();
        if (!Files.isDirectory(folder)) {
            return warps;
        }
        List<Path> files = new ArrayList<>();
        List<Failure> failures = new ArrayList<>();
        try {
            Files.walkFileTree(folder, EnumSet.of(FileVisitOption.FOLLOW_LINKS), Integer.MAX_VALUE,
                    new SimpleFileVisitor<>() {
                        @Override
                        public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                            if (attributes.isRegularFile() && file.getFileName().toString().endsWith(".yml")) {
                                files.add(file);
                            }
                            return FileVisitResult.CONTINUE;
                        }

                        @Override
                        public FileVisitResult visitFileFailed(Path file, IOException e) {
                            failures.add(new Failure(file, "could not be read (" + e + ")"));
                            return FileVisitResult.CONTINUE;
                        }

                        @Override
                        public FileVisitResult postVisitDirectory(Path dir, IOException e) {
                            if (e != null) {
                                failures.add(new Failure(dir, "could not be read to the end (" + e + ")"));
                            }
                            return FileVisitResult.CONTINUE;
                        }
                    });
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().warning("GeoGuessr could not read the warp folder " + folder + ": " + e);
            return warps;
        }
        files.sort(Comparator.naturalOrder());
        for (Path file : files) {
            try {
                WarpPoint warp = parse(file, worldName);
                if (warp != null) {
                    warps.add(warp);
                }
            } catch (InvalidConfigurationException e) {
                failures.add(new Failure(file, "not valid YAML (" + firstLine(e.getMessage()) + ")"));
            } catch (NotAWarp e) {
                failures.add(new Failure(file, e.getMessage()));
            } catch (IOException | RuntimeException e) {
                failures.add(new Failure(file, "could not be read (" + e + ")"));
            }
        }
        if (!failures.isEmpty()) {
            // R35 (i): the first in path order, with its cause
            Failure first = failures.stream().min(Comparator.comparing(Failure::path)).orElseThrow();
            // M7: a folder the walk couldn't read counts too
            plugin.getLogger().warning("GeoGuessr skipped " + failures.size() + " warp file(s) or folder(s) it could "
                    + "not read; the first was " + first.path().getFileName() + ": " + first.cause() + ".");
        }
        return warps;
    }

    /** The first line of a message: a YAML parser's message goes on with the place of the error. */
    private static String firstLine(String message) {
        if (message == null) {
            return "no details";
        }
        String line = message.strip();
        int end = line.indexOf('\n');
        return (end < 0 ? line : line.substring(0, end)).strip();
    }

    /** A YAML file that is no warp. */
    private static final class NotAWarp extends Exception {
        NotAWarp() {
            super("it has no name, type or location (world, x, y and z)");
        }
    }

    /** The warp in the file, or null when it is not a public warp of this world. Throws when the file is no warp. */
    private WarpPoint parse(Path file, String worldName) throws IOException, InvalidConfigurationException, NotAWarp {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(Files.readString(file));
        String name = yaml.getString("name");
        String type = yaml.getString("type");
        ConfigurationSection location = yaml.getConfigurationSection("location");
        if (name == null || type == null || location == null || !location.isString("world")
                || !location.isDouble("x") && !location.isInt("x")
                || !location.isDouble("y") && !location.isInt("y")
                || !location.isDouble("z") && !location.isInt("z")) {
            throw new NotAWarp();
        }
        if (!type.strip().equalsIgnoreCase("PUBLIC") || !worldName.equals(location.getString("world"))) {
            return null;
        }
        return new WarpPoint(name, location.getDouble("x"), location.getDouble("y"), location.getDouble("z"));
    }
}
