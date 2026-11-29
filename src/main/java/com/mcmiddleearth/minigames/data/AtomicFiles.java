package com.mcmiddleearth.minigames.data;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFileAttributes;
import java.util.UUID;

/**
 * Whole-file writes: the content goes to a temp file in the same folder, then replaces the target in one move.
 * A crash leaves either the old file or the new one, never half of one. The temp file is created through the
 * target's folder, so it also works when that folder is a symlink (Races/markerData on 7 servers).
 */
public final class AtomicFiles {

    private AtomicFiles() {
    }

    /** Replaces {@code target} with {@code content}. */
    public static void write(Path target, byte[] content) throws IOException {
        Path absolute = target.toAbsolutePath();
        Path dir = absolute.getParent();
        // Not Files.createTempFile: that makes the file owner-only (0600) and the move would keep it. A plain
        // CREATE_NEW gets the default permissions (umask), like 2.6.3's FileOutputStream did.
        Path tmp = dir.resolve("." + absolute.getFileName() + "." + UUID.randomUUID() + ".tmp");
        try {
            try (OutputStream out = Files.newOutputStream(tmp, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                out.write(content);
            }
            copyPermissions(absolute, tmp);
            try {
                Files.move(tmp, absolute, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, absolute, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** A rewrite keeps the mode and group of the file it replaces (shared markers). Failures are ignored. */
    private static void copyPermissions(Path from, Path to) {
        if (!Files.exists(from)) {
            return;
        }
        try {
            PosixFileAttributeView source = Files.getFileAttributeView(from, PosixFileAttributeView.class);
            PosixFileAttributeView target = Files.getFileAttributeView(to, PosixFileAttributeView.class);
            if (source == null || target == null) {
                return;
            }
            PosixFileAttributes attributes = source.readAttributes();
            target.setPermissions(attributes.permissions());
            try {
                target.setGroup(attributes.group());
            } catch (IOException | RuntimeException ignored) {
                // not allowed to change the group: the permissions are what matters
            }
        } catch (IOException | RuntimeException ignored) {
            // keep the default permissions
        }
    }

    /** Replaces {@code target} with {@code content}, encoded as UTF-8. */
    public static void writeString(Path target, String content) throws IOException {
        write(target, content.getBytes(StandardCharsets.UTF_8));
    }
}
