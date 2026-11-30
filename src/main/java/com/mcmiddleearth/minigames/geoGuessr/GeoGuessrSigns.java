package com.mcmiddleearth.minigames.geoGuessr;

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

import java.util.*;

/**
 * Hides the front text of the signs near a GeoGuessr warp for one round, and puts it back (spec §5.3: Paper's
 * component sign API, {@code getSide(Side.FRONT)}). While the text is hidden it is also in the plugin's
 * {@link GeoGuessrSignBackup} ({@code restoreGeo.yml}, 2.6.3's format), so {@code /game restoresigns} can undo a crash.
 * When the round puts its text back, its signs leave the file, also those that could not be put back (R40): they are
 * no longer signs, and 2.6.3's reader would throw on them.
 *
 * @author Jubo
 */

public class GeoGuessrSigns {

    private static final int LINES = 4;

    private final GeoGuessrSignBackup backup;

    /** The front lines of every sign this round hid, by its block. */
    private final Map<Location, List<Component>> hidden = new LinkedHashMap<>();

    public GeoGuessrSigns(GeoGuessrSignBackup backup){
        this.backup = backup;
    }

    /**
     * Blanks the front of every sign in the cube of side 2·radius+1 around the location, as 2.6.3 did, and adds their
     * text to {@code restoreGeo.yml}. Every sign type counts, standing, on a wall or hanging, of every wood (R40):
     * 2.6.3 knew only 16 of them, and the others gave the place away. When no sign is found nothing is written, so a
     * backup left by an interrupted round stays.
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
        if(!hidden.isEmpty()) {
            backup.hidden(this, hidden);
        }
    }

    /**
     * Puts the hidden text back, then forgets it, so a second call does nothing. A block that is no longer a sign is
     * skipped (2.6.3 threw a ClassCastException there). Then this round's signs leave {@code restoreGeo.yml}, which
     * keeps only other live rounds' signs (empty when there are none). When this store hid nothing, the file is left
     * as it is.
     */
    public void replaceSigns(){
        if(hidden.isEmpty()) {
            return;
        }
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
        backup.restored(this);
    }

    /**
     * Restores the signs saved in {@code restoreGeo.yml} in the player's world: the file holds no world. The file is
     * then rewritten with only the entries that were skipped because their block is not a sign (in this world: the
     * player may be in the wrong one), so a second restore never writes old text over newer edits. Returns how many
     * were skipped.
     */
    public static int restoreSigns(Player player){
        int skipped = 0;
        List<GeoGuessrSignBackup.SavedSign> notRestored = new ArrayList<>();
        FileConfiguration config = YamlConfiguration.loadConfiguration(GeoGuessrSignBackup.file());
        for(int i = 0; config.contains(String.valueOf(i)); i++){
            ConfigurationSection entry = config.getConfigurationSection(String.valueOf(i));
            if(entry == null) {
                skipped++;      // not an entry at all: it can never be restored, so it isn't kept
                continue;
            }
            List<String> lines = new ArrayList<>();
            for(int line = 0; line < LINES; line++){
                String text = entry.getString(String.valueOf(line));
                lines.add(text == null ? "" : text);
            }
            Location loc = new Location(player.getWorld(), entry.getDouble("x"), entry.getDouble("y"), entry.getDouble("z"));
            if(!(loc.getBlock().getState() instanceof Sign sign)) {
                skipped++;
                notRestored.add(new GeoGuessrSignBackup.SavedSign(loc.getX(), loc.getY(), loc.getZ(), lines));
                continue;
            }
            SignSide front = sign.getSide(Side.FRONT);
            for(int line = 0; line < LINES; line++){
                front.line(line, LegacyText.fromSection(lines.get(line)));
            }
            sign.update();
        }
        GeoGuessrSignBackup.write(notRestored);
        return skipped;
    }
}
