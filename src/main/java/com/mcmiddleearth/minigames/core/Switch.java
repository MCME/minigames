package com.mcmiddleearth.minigames.core;

/** The per-game switches. {@link #key()} is the key 2.6.3 used in its switch map and shows as the GUI item name. */
public enum Switch {
    FLIGHT("flight"),
    TELEPORT("teleport"),
    PRIVATE("privat"),
    WARP("warp"),
    SPECTATE("spectate"),
    SAVE("save"),
    COLLISION("collision"),
    INVISIBLE("invisible"),
    SIGNS("signs"),
    GLOW("glow"),
    THROWABLE("throwable"),
    POINTS("points");

    private final String key;

    Switch(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }
}
