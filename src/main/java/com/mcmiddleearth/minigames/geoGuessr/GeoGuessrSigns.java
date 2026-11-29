package com.mcmiddleearth.minigames.geoGuessr;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.data.AtomicFiles;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.text.LegacyText;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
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

/**
 * Hides the front text of the signs near a GeoGuessr warp for one round, and puts it back (spec §5.3: Paper's
 * component sign API, {@code getSide(Side.FRONT)}). While the text is hidden it is also kept in
 * {@code GeoGuessrRestore/restoreGeo.yml}, so {@code /game restoresigns} can undo a crash. The file keeps 2.6.3's
 * format, so a 2.6.3 jar reads what 3.0 wrote: {@code '<i>': {x, y, z (doubles), '0'…'3': <the line as § text>}},
 * with no world.
 *
 * @author Jubo
 */

public class GeoGuessrSigns {

    /** The sign types 2.6.3 hid: eight kinds of wood, standing and on a wall. */
    private static final Set<Material> SIGNS = EnumSet.of(
            Material.OAK_SIGN,
            Material.OAK_WALL_SIGN,
            Material.SPRUCE_SIGN,
            Material.SPRUCE_WALL_SIGN,
            Material.ACACIA_SIGN,
            Material.ACACIA_WALL_SIGN,
            Material.BIRCH_SIGN,
            Material.BIRCH_WALL_SIGN,
            Material.CRIMSON_SIGN,
            Material.CRIMSON_WALL_SIGN,
            Material.JUNGLE_SIGN,
            Material.JUNGLE_WALL_SIGN,
            Material.WARPED_SIGN,
            Material.WARPED_WALL_SIGN,
            Material.DARK_OAK_SIGN,
            Material.DARK_OAK_WALL_SIGN
    );

    private static final int LINES = 4;

    /** The front lines of every sign this round hid, by its block. */
    private final Map<Location, List<Component>> hidden = new LinkedHashMap<>();

    public GeoGuessrSigns(){}

    private static File restoreFile() {
        return new File(PluginData.getGeoGuessrRestoreDir(), "restoreGeo.yml");
    }

    /**
     * Blanks the front of every sign in the cube of side 2·radius+1 around the location, as 2.6.3 did, and writes
     * their text to {@code restoreGeo.yml} (the file is replaced whole, also when no sign was found).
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
                    if(SIGNS.contains(block.getType()) && block.getState() instanceof Sign sign){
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
        writeRestoreFile();
    }

    /**
     * Puts the hidden text back, then forgets it, so a second call does nothing. A block that is no longer a sign is
     * skipped (2.6.3 threw a ClassCastException there).
     */
    public void replaceSigns(){
        for (Map.Entry<Location,List<Component>> entry : hidden.entrySet()) {
            Block block = entry.getKey().getBlock();
            if(!(block.getState() instanceof Sign sign)) {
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
    }

    /** Written whole through AtomicFiles (R26). 2.6.3 deleted the file first and then saved it. */
    private void writeRestoreFile(){
        FileConfiguration config = new YamlConfiguration();
        int i = 0;
        for(Map.Entry<Location,List<Component>> entry : hidden.entrySet()){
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
            MiniGamesPlugin.getPluginInstance().getLogger().log(Level.SEVERE,
                    "Could not save the hidden sign text to " + file + ".", e);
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
