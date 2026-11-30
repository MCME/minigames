package com.mcmiddleearth.minigames.game;

import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** Records what a game does to the Dynmap map, by player name; Dynmap itself is absent in tests. */
final class MapLog implements MapVisibility {

    final List<String> hidden = new ArrayList<>();
    final List<String> shown = new ArrayList<>();

    @Override
    public void hide(Player player) {
        hidden.add(player.getName());
    }

    @Override
    public void show(Player player) {
        shown.add(player.getName());
    }

    /** A log that the game reports to from now on. */
    static MapLog watch(GeoGuessrGame game) {
        MapLog log = new MapLog();
        game.setMapVisibility(log);
        return log;
    }

    /** A log that the game reports to from now on. */
    static MapLog watch(WerewolfGame game) {
        MapLog log = new MapLog();
        game.setMapVisibility(log);
        return log;
    }
}
