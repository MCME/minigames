package com.mcmiddleearth.minigames.data;

import java.io.File;
import java.io.IOException;
import java.util.Optional;

/** The one checker every file name from a command passes before it reaches a path (fix 1.20). */
public final class FileNames {

    private FileNames() {
    }

    /**
     * The file {@code <dir>/<name>.<ext>}, or empty when the name is blank, only dots, contains {@code /},
     * {@code \} or {@code ..}, or resolves outside {@code dir}. {@code ext} is given without the dot.
     */
    public static Optional<File> resolve(File dir, String name, String ext) {
        if (name == null || name.isBlank()
                || name.contains("/") || name.contains("\\") || name.contains("..")
                || name.chars().allMatch(c -> c == '.')
                || name.chars().anyMatch(c -> c < 0x20)) {
            return Optional.empty();
        }
        File file = new File(dir, ext == null || ext.isEmpty() ? name : name + "." + ext);
        try {
            File canonicalDir = dir.getCanonicalFile();
            File parent = file.getCanonicalFile().getParentFile();
            if (parent == null || !parent.equals(canonicalDir)) {
                return Optional.empty();
            }
        } catch (IOException e) {
            return Optional.empty();
        }
        return Optional.of(file);
    }
}
