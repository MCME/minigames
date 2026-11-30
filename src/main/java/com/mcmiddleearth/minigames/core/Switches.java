package com.mcmiddleearth.minigames.core;

import com.mcmiddleearth.minigames.game.GameType;

import java.util.EnumMap;
import java.util.Map;

/**
 * The switch values of one game. 2.6.3 kept a single static map for all games; each game now owns one instance,
 * which starts from {@link #defaultsFor(GameType)}.
 */
public final class Switches {

    private final Map<Switch, Boolean> values = new EnumMap<>(Switch.class);

    private Switches() {
    }

    /**
     * What the first game of a type saw after a 2.6.3 boot: the static initialiser, then the hidden submit quiz's
     * constructor (warp, flight and teleport on), then the type's own constructor writes.
     */
    public static Switches defaultsFor(GameType type) {
        Switches s = new Switches();
        s.values.put(Switch.FLIGHT, false);
        s.values.put(Switch.TELEPORT, false);
        s.values.put(Switch.PRIVATE, false);
        s.values.put(Switch.WARP, true);
        s.values.put(Switch.SPECTATE, true);
        s.values.put(Switch.SAVE, true);
        s.values.put(Switch.COLLISION, true);
        s.values.put(Switch.INVISIBLE, true);
        s.values.put(Switch.SIGNS, true);
        s.values.put(Switch.GLOW, false);
        s.values.put(Switch.THROWABLE, true);
        s.values.put(Switch.POINTS, true);
        switch (type) {
            case LORE_QUIZ -> {
                s.values.put(Switch.FLIGHT, true);
                s.values.put(Switch.TELEPORT, true);
            }
            case RACE, GEO_GUESSR -> s.values.put(Switch.COLLISION, false);
            case WEREWOLF -> s.values.put(Switch.FLIGHT, true);
            default -> {
            }
        }
        return s;
    }

    public boolean get(Switch s) {
        return values.get(s);
    }

    public void set(Switch s, boolean value) {
        values.put(s, value);
    }
}
