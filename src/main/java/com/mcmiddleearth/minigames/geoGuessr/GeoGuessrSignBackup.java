package com.mcmiddleearth.minigames.geoGuessr;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.data.AtomicFiles;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.text.LegacyText;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * {@code GeoGuessrRestore/restoreGeo.yml}, the crash backup of the sign text that GeoGuessr rounds hide. One file
 * serves every game on the server, so it holds the hidden signs of ALL live rounds (R42): one round's end never drops
 * another live round's backup. It is rewritten whole through AtomicFiles whenever a round hides or restores signs,
 * and is empty when no round has any hidden. Main thread only. Owned by the plugin.
 *
 * <p>The format is 2.6.3's, so 2.6.3 reads what 3.0 writes: {@code '<i>': {x, y, z (doubles), '0'…'3': <the line as
 * § text>}}, numbered from '0' with no gap (2.6.3's reader stops at the first missing number), with no world.
 */
public final class GeoGuessrSignBackup {

    /** One saved sign: where it is, and its four front lines as § text. */
    public record SavedSign(double x, double y, double z, List<String> lines) {

        public SavedSign {
            lines = List.copyOf(lines);
        }

        static SavedSign of(Location location, List<Component> text) {
            List<String> lines = new ArrayList<>();
            for (Component line : text) {
                lines.add(LegacyText.toSection(line));
            }
            return new SavedSign(location.getX(), location.getY(), location.getZ(), lines);
        }
    }

    /** The hidden signs of each live round, by the round's sign store, in the order the rounds hid them. */
    private final Map<Object, List<SavedSign>> live = new LinkedHashMap<>();

    /** The round hid these signs: they join the backup. */
    public void hidden(Object round, Map<Location, List<Component>> signs) {
        List<SavedSign> saved = new ArrayList<>();
        for (Map.Entry<Location, List<Component>> sign : signs.entrySet()) {
            saved.add(SavedSign.of(sign.getKey(), sign.getValue()));
        }
        live.put(round, saved);
        write(all());
    }

    /** The round put its signs back: they leave the backup. Does nothing for a round that hid none. */
    public void restored(Object round) {
        if (live.remove(round) != null) {
            write(all());
        }
    }

    private List<SavedSign> all() {
        List<SavedSign> all = new ArrayList<>();
        for (List<SavedSign> signs : live.values()) {
            all.addAll(signs);
        }
        return all;
    }

    static File file() {
        return new File(PluginData.getGeoGuessrRestoreDir(), "restoreGeo.yml");
    }

    /** Replaces the file with these signs; none gives an empty file, like the one PluginData creates. */
    static void write(List<SavedSign> signs) {
        FileConfiguration config = new YamlConfiguration();
        int i = 0;
        for (SavedSign sign : signs) {
            ConfigurationSection section = config.createSection(String.valueOf(i));
            section.set("x", sign.x());
            section.set("y", sign.y());
            section.set("z", sign.z());
            for (int line = 0; line < sign.lines().size(); line++) {
                section.set(String.valueOf(line), sign.lines().get(line));
            }
            i++;
        }
        File file = file();
        try {
            Files.createDirectories(file.toPath().getParent());
            AtomicFiles.writeString(file.toPath(), config.saveToString());
        } catch (IOException e) {
            // also reached from onDisable (a game ends at a server stop), when the instance may be going
            MiniGamesPlugin plugin = MiniGamesPlugin.getPluginInstance();
            Logger log = plugin != null ? plugin.getLogger() : Logger.getLogger(GeoGuessrSignBackup.class.getName());
            log.log(Level.SEVERE, "Could not save the hidden sign text to " + file + ".", e);
        }
    }
}
