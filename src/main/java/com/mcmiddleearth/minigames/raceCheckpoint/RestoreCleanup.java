package com.mcmiddleearth.minigames.raceCheckpoint;

import com.mcmiddleearth.pluginutil.plotStoring.InvalidRestoreDataException;
import com.mcmiddleearth.pluginutil.plotStoring.MCMEPlotFormat;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.GZIPInputStream;

/**
 * Restores the blocks of every race marker that was still placed when the server stopped, at each enable (fix 1.2).
 * 2.6.3 stopped at the first file it could not read, so one bad file was logged again on every boot and kept all
 * the others from being restored. Here every file is tried. A file that cannot be read, or that names a world
 * that is not loaded, moves to {@code unreadable/} with one WARN line, and the rest carry on.
 * The {@code .res} format is PluginUtils' {@link MCMEPlotFormat}; it is only read through that class.
 */
public final class RestoreCleanup {

    private static final String RESTORE_EXT = ".res";
    static final String UNREADABLE_DIR = "unreadable";

    private RestoreCleanup() {
    }

    /** Restores and deletes every {@code .res} file in the folder. Returns how many it moved to {@code unreadable/}. */
    public static int run(File restoreDir, Logger log) {
        if (!restoreDir.isDirectory()) {
            return 0;
        }
        File[] files = restoreDir.listFiles(f -> f.isFile() && f.getName().endsWith(RESTORE_EXT));
        if (files == null) {
            return 0;
        }
        Arrays.sort(files);
        int moved = 0;
        for (File file : files) {
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(
                    new GZIPInputStream(new FileInputStream(file))))) {
                new MCMEPlotFormat().load(in);
            } catch (IOException | InvalidRestoreDataException | RuntimeException ex) {
                // The stream is closed before this block runs, so the file can move.
                if (moveAside(file, restoreDir, ex, log)) {
                    moved++;
                }
                continue;
            }
            if (!file.delete()) {
                log.warning("Restored race marker " + file.getName() + ", but could not delete its restore file.");
            }
        }
        return moved;
    }

    private static boolean moveAside(File file, File restoreDir, Exception cause, Logger log) {
        try {
            Path dir = Files.createDirectories(restoreDir.toPath().resolve(UNREADABLE_DIR));
            Path target = dir.resolve(file.getName());
            for (int i = 1; Files.exists(target); i++) {
                target = dir.resolve(file.getName() + "." + i);
            }
            Files.move(file.toPath(), target);
            log.warning("Race marker restore file " + file.getName() + " can't be restored (" + describe(cause)
                    + "). Moved to " + UNREADABLE_DIR + "/" + target.getFileName() + ".");
            return true;
        } catch (IOException | RuntimeException e) {
            log.log(Level.SEVERE, "Race marker restore file " + file.getName() + " can't be restored ("
                    + describe(cause) + ") and could not be moved aside: " + e);
            return false;
        }
    }

    private static String describe(Exception ex) {
        return ex.getClass().getSimpleName() + (ex.getMessage() == null ? "" : ": " + ex.getMessage());
    }
}
