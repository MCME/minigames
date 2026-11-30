package com.mcmiddleearth.minigames.geoGuessr;

/** One public warp as GeoGuessr uses it: a name to guess and the place to send the players to. */
public record WarpPoint(String name, double x, double y, double z) {
}
