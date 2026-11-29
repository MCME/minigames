package com.mcmiddleearth.minigames.geoGuessr;

import com.mcmiddleearth.minigames.data.PluginData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;

/**
 *
 * @author Jubo
 */

public class GeoGuessrAreas {

    private File file;
    private FileConfiguration config;
    String area = "a";

    public GeoGuessrAreas(String area){
        this.file = new File(PluginData.getGeoGuessrDir(),"areas.yml");
        config = YamlConfiguration.loadConfiguration(file);
        this.area = area;
    }

    public int x1(){
        ConfigurationSection section = config.getConfigurationSection(area);
        return section == null ? 0 : section.getInt("x1");
    }

    public int x2(){
        ConfigurationSection section = config.getConfigurationSection(area);
        return section == null ? 0 : section.getInt("x2");
    }

    public int z1(){
        ConfigurationSection section = config.getConfigurationSection(area);
        return section == null ? 0 : section.getInt("z1");
    }

    public int z2(){
        ConfigurationSection section = config.getConfigurationSection(area);
        return section == null ? 0 : section.getInt("z2");
    }

    public String getName(){
        // no areas.yml, or no such section: null, which the game reads as "all"
        ConfigurationSection section = config.getConfigurationSection(area);
        return section == null ? null : section.getString("name");
    }

    public void setArea(String area){
        this.area = area;
    }

    public boolean containsArea(String area){
        if(config.contains(area)){
            return true;
        }
        this.area = "a";
        return false;
    }
}
