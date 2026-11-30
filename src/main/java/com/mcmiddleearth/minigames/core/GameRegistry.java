package com.mcmiddleearth.minigames.core;

import com.mcmiddleearth.minigames.game.AbstractGame;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The games that exist on this server, in creation order. Owned by the plugin instance. */
public class GameRegistry {

    private final List<AbstractGame> games = new ArrayList<>();

    public void add(AbstractGame game) {
        games.add(game);
    }

    public void remove(AbstractGame game) {
        games.remove(game);
    }

    /** The game the player takes part in as a player (2.6.3's isInGame, over all games). Spectators are not counted. */
    public Optional<AbstractGame> gameOf(UUID player) {
        for (AbstractGame game : games) {
            if (game.isInGame(player)) {
                return Optional.of(game);
            }
        }
        return Optional.empty();
    }

    /** The game the player spectates. */
    public Optional<AbstractGame> gameSpectatedBy(UUID player) {
        for (AbstractGame game : games) {
            if (game.isSpectating(player)) {
                return Optional.of(game);
            }
        }
        return Optional.empty();
    }

    /** Name lookup as in 2.6.3: case-insensitive. */
    public Optional<AbstractGame> byName(String name) {
        for (AbstractGame game : games) {
            if (game.getName().equalsIgnoreCase(name)) {
                return Optional.of(game);
            }
        }
        return Optional.empty();
    }

    /** The games in creation order, as a read-only view: add and remove only through this registry. */
    public List<AbstractGame> all() {
        return Collections.unmodifiableList(games);
    }

    public boolean isInAnyGame(UUID player) {
        return gameOf(player).isPresent();
    }
}
