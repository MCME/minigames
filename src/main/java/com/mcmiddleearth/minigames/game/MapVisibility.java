package com.mcmiddleearth.minigames.game;

import com.mcmiddleearth.pluginutil.DynmapUtil;
import org.bukkit.entity.Player;

/**
 * What a game does to the Dynmap map when it hides a player. The games go through PluginUtils' {@link DynmapUtil},
 * which does nothing when Dynmap is absent; a test replaces it to see the calls, since Dynmap is absent in tests.
 */
interface MapVisibility {

    void hide(Player player);

    void show(Player player);

    /** The real map, through PluginUtils. */
    MapVisibility DYNMAP = new MapVisibility() {
        @Override
        public void hide(Player player) {
            DynmapUtil.hide(player);
        }

        @Override
        public void show(Player player) {
            DynmapUtil.show(player);
        }
    };
}
