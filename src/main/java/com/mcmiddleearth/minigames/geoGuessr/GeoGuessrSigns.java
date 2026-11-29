package com.mcmiddleearth.minigames.geoGuessr;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.data.AtomicFiles;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.text.LegacyText;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Hides the front text of the signs near a GeoGuessr warp for one round, and puts it back (spec §5.3: Paper's
 * component sign API, {@code getSide(Side.FRONT)}). While the text is hidden it is also kept in
 * {@code GeoGuessrRestore/restoreGeo.yml}, so {@code /game restoresigns} can undo a crash. The file keeps 2.6.3's
 * format, so a 2.6.3 jar reads what 3.0 wrote: {@code '<i>': {x, y, z (doubles), '0'…'3': <the line as § text>}},
 * with no world. Once the round's text is back, the file keeps only the signs that could not be put back (empty when
 * all came back), so a later {@code /game restoresigns} never writes old text over newer edits (R40).
 *
 * @author Jubo
 */

public class GeoGuessrSigns {

    private static final int LINES = 4;

    /** The front lines of every sign this round hid, by its block. */
    private final Map<Location, List<Component>> hidden = new LinkedHashMap<>();

    public GeoGuessrSigns(){}

    private static File restoreFile() {
        return new File(PluginData.getGeoGuessrRestoreDir(), "restoreGeo.yml");
    }

    /**
     * Blanks the front of every sign in the cube of side 2·radius+1 around the location, as 2.6.3 did, and writes
     * their text to {@code restoreGeo.yml} (the file is replaced whole, also when no sign was found). Every sign type
     * counts, standing, on a wall or hanging, of every wood (R40): 2.6.3 knew only 16 of them, and the others gave the
     * place away.
     */
    public void removeSigns(Location location, double radius) {
        World world = location.getWorld();
        double xloc = location.getX();
        double yloc = location.getY();
        double zloc = location.getZ();

        for(int x =  (int)(xloc-radius);x <= (xloc+radius); x++){
            for(int y =(int)(yloc-radius);y<=(yloc+radius);y++){
                for(int z = (int)(zloc-radius);z<=(zloc+radius);z++){
                    Block block = world.getBlockAt(x, y, z);
                    if(Tag.ALL_SIGNS.isTagged(block.getType()) && block.getState() instanceof Sign sign){
                        SignSide front = sign.getSide(Side.FRONT);
                        List<Component> text = new ArrayList<>(front.lines());
                        for(int i = 0; i < LINES; i++){
                            front.line(i, Component.empty());
                        }
                        hidden.put(block.getLocation(), text);
                        sign.update();
                    }
                }
            }
        }
        writeRestoreFile(hidden);
    }

    /**
     * Puts the hidden text back, then forgets it, so a second call does nothing. A block that is no longer a sign is
     * skipped (2.6.3 threw a ClassCastException there) and stays in {@code restoreGeo.yml}; the file is rewritten
     * with only those, so it is empty when every sign came back. When this store hid nothing, the file is left as it
     * is: it may hold the signs of an interrupted round.
     */
    public void replaceSigns(){
        if(hidden.isEmpty()) {
            return;
        }
        Map<Location,List<Component>> notRestored = new LinkedHashMap<>();
        for (Map.Entry<Location,List<Component>> entry : hidden.entrySet()) {
            Block block = entry.getKey().getBlock();
            if(!(block.getState() instanceof Sign sign)) {
                notRestored.put(entry.getKey(), entry.getValue());
                continue;
            }
            SignSide front = sign.getSide(Side.FRONT);
            List<Component> text = entry.getValue();
            for(int i = 0; i < LINES; i++){
                front.line(i, text.get(i));
            }
            sign.update();
        }
        hidden.clear();
        writeRestoreFile(notRestored);
    }

    /**
     * Written whole through AtomicFiles (R26), numbered from '0' with no gap, because 2.6.3's reader stops at the
     * first missing number. No entry gives an empty file. 2.6.3 deleted the file first and then saved it.
     */
    private static void writeRestoreFile(Map<Location,List<Component>> signs){
        FileConfiguration config = new YamlConfiguration();
        int i = 0;
        for(Map.Entry<Location,List<Component>> entry : signs.entrySet()){
            ConfigurationSection section = config.createSection(String.valueOf(i));
            section.set("x",entry.getKey().getX());
            section.set("y",entry.getKey().getY());
            section.set("z",entry.getKey().getZ());
            for(int line = 0; line < LINES; line++){
                section.set(String.valueOf(line), LegacyText.toSection(entry.getValue().get(line)));
            }
            i++;
        }
        File file = restoreFile();
        try {
            Files.createDirectories(file.toPath().getParent());
            AtomicFiles.writeString(file.toPath(), config.saveToString());
        } catch (IOException e) {
            // also reached from onDisable (a game ends at a server stop), when the instance may be going
            MiniGamesPlugin plugin = MiniGamesPlugin.getPluginInstance();
            Logger log = plugin != null ? plugin.getLogger() : Logger.getLogger(GeoGuessrSigns.class.getName());
            log.log(Level.SEVERE, "Could not save the hidden sign text to " + file + ".", e);
        }
    }

    /**
     * Restores the signs saved in {@code restoreGeo.yml} in the player's world: the file holds no world. Returns how
     * many could not be restored because the block is no longer a sign.
     */
    public int restoreSigns(Player player){
        int skipped = 0;
        FileConfiguration config = YamlConfiguration.loadConfiguration(restoreFile());
        for(int i = 0; config.contains(String.valueOf(i)); i++){
            ConfigurationSection entry = config.getConfigurationSection(String.valueOf(i));
            if(entry == null) {
                skipped++;
                continue;
            }
            Location loc = new Location(player.getWorld(), entry.getDouble("x"), entry.getDouble("y"), entry.getDouble("z"));
            if(!(loc.getBlock().getState() instanceof Sign sign)) {
                skipped++;
                continue;
            }
            SignSide front = sign.getSide(Side.FRONT);
            for(int line = 0; line < LINES; line++){
                String text = entry.getString(String.valueOf(line));
                front.line(line, text == null ? Component.empty() : LegacyText.fromSection(text));
            }
            sign.update();
        }
        return skipped;
    }
}
