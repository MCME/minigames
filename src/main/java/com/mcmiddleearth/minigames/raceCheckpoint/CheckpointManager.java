/*
 * Copyright (C) 2015 MCME
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package com.mcmiddleearth.minigames.raceCheckpoint;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.Location;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.json.simple.parser.ParseException;

import java.io.File;
import java.io.FileNotFoundException;
import com.mcmiddleearth.minigames.data.AtomicFiles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.function.Predicate;
import java.util.logging.Level;

/**
 *
 * @author Eriol_Eandur
 */
public class CheckpointManager {
    
    String gameName;
   
    public static final int FAR_DISTANCE = 21;
    
    public static final int NEAR_DISTANCE = 10;
 
    private Checkpoint start;
    private Checkpoint finish;
    private final LinkedList<Checkpoint> checkpoints = new LinkedList<>();
    
    private String checkpointMarker, startMarker, finishMarker;
    
    private int checkpointCount = 0;
    
    public CheckpointManager(String gameName) {
        this.gameName = gameName;
    }
    
    public void deleteCheckpoints() {
        if(start!=null) start.delete();
        if(finish!=null) finish.delete();
        for(Checkpoint check:checkpoints) {
            if(check!=null) check.delete();
        }
    }
    
    public boolean setStartLocation(Location loc) {
        if(isLocationValid(loc, start)) {
            if(start==null) {
                start = new Checkpoint(loc, gameName+"Start", startMarker);
            }
            else {
                start.setLocation(loc);
            }
            setLables();
            return true;
        }
        return false;
    }
   
    public boolean setFinishLocation(Location loc) {
        if(isLocationValid(loc, finish)) {
            if(finish==null) {
                finish = new Checkpoint(loc, gameName+"Finish", finishMarker);
            }
            else {
                finish.setLocation(loc);
            }
            setLables();
            return true;
        }
        return false;
    }
    
    public boolean setCheckpointLocation(Location loc, int id) {
        if(isIdValid(id) && isLocationValid(loc, checkpoints.get(indexFromId(id)))) {
            checkpoints.get(indexFromId(id)).setLocation(loc);
            setLables();
            return true;
        }
        return false;
    }
   
    public boolean addCheckpointLocation(Location loc) {
        if(isLocationValid(loc, null)) {
            if(checkpoints.add(new Checkpoint(loc, nextCheckpointName(), checkpointMarker))) {
                setLables();
                return true;
            }
        }
        return false;
    }
    
    public boolean insertCheckpointLocation(Location loc, int id) {
        if(isIdValid(id) && isLocationValid(loc, checkpoints.get(indexFromId(id)))) {
            checkpoints.add(indexFromId(id), new Checkpoint(loc, nextCheckpointName(), checkpointMarker));
            setLables();
            return true;
        }
        return false;
    }
    
    public boolean removeCheckpointLocation(int id) {    
        if(isIdValid(id)) {
            checkpoints.get(indexFromId(id)).delete();
            checkpoints.remove(indexFromId(id));
            setLables();
            return true;
            }
        return false;
    }
   
    public boolean removeCheckpointLocation(Location loc) {    
        for(Checkpoint search: checkpoints) {
            if(isNear(search.getLocation(),loc)) {
                search.delete();
                checkpoints.remove(search);
                setLables();
                return true;
            }
        }
        return false;
    }
    
    private void setLables() {
        if(start!=null) start.setLabel(gameName, "START");
        if(finish!=null) finish.setLabel(gameName, "FINISH");
        for(Checkpoint check: checkpoints) {
            check.setLabel(gameName, idFromIndex(checkpoints.indexOf(check))+"");
        }
    }
   
    public void setStartMarker(String name) throws FileNotFoundException {
        if(!Checkpoint.markerExists(name)){
            throw new FileNotFoundException();
        }
        startMarker = name;
        if(start!=null) {
            start.setMarker(startMarker);
            setLables();
        }
    }
    
    public void setFinishMarker(String name) throws FileNotFoundException {
        if(!Checkpoint.markerExists(name)){
            throw new FileNotFoundException();
        }
        finishMarker = name;
        if(finish!=null) {
            finish.setMarker(finishMarker);
            setLables();
        }
    }

    public void setCheckpointMarker(String name) throws FileNotFoundException {
        if(!Checkpoint.markerExists(name)){
            throw new FileNotFoundException();
        }
        checkpointMarker = name;
        for(Checkpoint check:checkpoints) {
            check.setMarker(checkpointMarker);
            setLables();
        }
    }
    
    public boolean setMarker(String name, Location loc) throws FileNotFoundException {
        if(!Checkpoint.markerExists(name)){
            throw new FileNotFoundException();
        }
        for(Checkpoint check: checkpoints) {
            if(isNear(loc,check.getLocation())) {
                check.setMarker(name);
                setLables();
                return true;
            }
        }
        return false;
    }
    
    public boolean isLocationValid(Location newLoc, Checkpoint toBeReplaced) {
        if(start!=null && toBeReplaced!=start && !isFar(start.getLocation(), newLoc)) {
            return false;
        }
        if(finish!=null && toBeReplaced!=finish && !isFar(finish.getLocation(),newLoc)) {
            return false;
        }
        for(Checkpoint search:checkpoints) {
            if(search!=toBeReplaced && !isFar(search.getLocation(), newLoc)) {
                return false;
            }
        }
        return true;
    }
    
    public boolean isIdValid(int id) {
        return id>0 && id<checkpoints.size()+1;
    }
    
    private static int indexFromId(int id) {
        return id-1;
    }
    
    private static int idFromIndex(int index) {
        return index+1;
    }
    
    public int getId(Checkpoint check) {
        return idFromIndex(checkpoints.indexOf(check));
    }
    
    public Checkpoint getCheckpoint(int id) {
        return checkpoints.get(indexFromId(id));
    }
    
    private String nextCheckpointName() {
        checkpointCount++;
        return gameName+"Check"+checkpointCount;
    }
    
    private static boolean isNear(Location loc1, Location loc2) {
        return loc1.getWorld().equals(loc2.getWorld()) && loc1.distance(loc2)<NEAR_DISTANCE;
    }
    
    private static boolean isFar(Location loc1, Location loc2) {
        return !loc1.getWorld().equals(loc2.getWorld()) || loc1.distance(loc2)>FAR_DISTANCE;
    }
    
    public void saveRace(File file, String description) throws IOException {
        if(start==null || finish ==null) {
            throw new IOException("No start/finish.");
        }
        JSONObject jStart = jCheckpoint(start);
        JSONObject jFinish = jCheckpoint(finish);
        JSONArray jCheckpointArray = new JSONArray();
        for (Checkpoint check : checkpoints) {
            jCheckpointArray.add(jCheckpoint(check));
        }
        JSONObject jRace = new JSONObject();
        jRace.put("description", description);
        jRace.put("start", jStart);
        jRace.put("finish", jFinish);
        jRace.put("checkpoints", jCheckpointArray);
        AtomicFiles.writeString(file.toPath(), jRace.toJSONString());
    }
    
    /**
     * A location as 2.6.3 wrote it: x, y, z, pitch and yaw are always JSON decimals ("100.0", never "100"), because
     * 2.6.3 casts them all to Double. The float angles keep their float text.
     */
    static JSONObject jLocation(Location loc) {
        JSONObject jLoc = new JSONObject();
        jLoc.put("world", loc.getWorld().getName());
        jLoc.put("x", loc.getX());
        jLoc.put("y", loc.getY());
        jLoc.put("z", loc.getZ());
        jLoc.put("pitch", Double.valueOf(Float.toString(loc.getPitch())));
        jLoc.put("yaw", Double.valueOf(Float.toString(loc.getYaw())));
        return jLoc;
    }

    /**
     * Reads a location written by {@link #jLocation}, or by hand with whole numbers ("x":100): 2.6.3's reader cast
     * every number to Double and threw on an integer. Null when the world is not loaded, as before.
     */
    static Location readLocation(JSONObject jParent, String key) {
        JSONObject jLoc = (JSONObject) jParent.get(key);
        World world = Bukkit.getWorld((String) jLoc.get("world"));
        if(world==null) {
            return null;
        }
        return new Location(world,
                ((Number) jLoc.get("x")).doubleValue(),
                ((Number) jLoc.get("y")).doubleValue(),
                ((Number) jLoc.get("z")).doubleValue(),
                ((Number) jLoc.get("yaw")).floatValue(),
                ((Number) jLoc.get("pitch")).floatValue());
    }

    public JSONObject jCheckpoint(Checkpoint check) {
        JSONObject jCheckpoint = new JSONObject();
        jCheckpoint.put("marker",check.getMarkerName());
        jCheckpoint.put("location",jLocation(check.getLocation()));
        return jCheckpoint;
    }
    
    /**
     * Loads the race file. A name with no file throws FileNotFoundException and logs nothing: the command answers
     * "File not found.", and 2.6.3's stack trace for it (prod log, 2026-10-03) said nothing more. A file that can't
     * be read or parsed is still logged.
     * <p>
     * Returns false, and changes nothing, when one of the race's locations is {@code inUse} (R37: another live race
     * holds that area, so a marker placed now would capture that race's marker in its restore data).
     */
    public boolean loadRace(File file, Predicate<Location> inUse) throws FileNotFoundException, ParseException{
        String input;
        try {
            input = Files.readString(file.toPath(), StandardCharsets.UTF_8);
        } catch (NoSuchFileException ex) {
            throw new FileNotFoundException(file+" (No such file)");
        } catch (IOException ex) {
            MiniGamesPlugin.getPluginInstance().getLogger().log(Level.SEVERE, null, ex);
            throw new FileNotFoundException(ex.getMessage());
        }
        JSONObject jInput;
        try {
            jInput = (JSONObject) new JSONParser().parse(input);
        } catch (ParseException ex) {
            MiniGamesPlugin.getPluginInstance().getLogger().log(Level.SEVERE, null, ex);
            throw ex;
        }

        List<Location> wanted = new ArrayList<>();
        wanted.add(readLocation((JSONObject)jInput.get("start"), "location"));
        wanted.add(readLocation((JSONObject)jInput.get("finish"), "location"));
        for (Object jCheck : (JSONArray) jInput.get("checkpoints")) {
            wanted.add(readLocation((JSONObject)jCheck, "location"));
        }
        for (Location loc : wanted) {
            if (loc != null && inUse.test(loc)) {
                return false;
            }
        }

        deleteCheckpoints();
        checkpointCount = 0;

        start = loadCheckpoint((JSONObject)jInput.get("start"), gameName+"Start");
        finish = loadCheckpoint((JSONObject)jInput.get("finish"), gameName+"Finish");
        JSONArray jCheckpoints = (JSONArray) jInput.get("checkpoints");
        for (Object jCheck : jCheckpoints) {
            checkpoints.add(loadCheckpoint((JSONObject)jCheck,gameName+nextCheckpointName()));
        }
        setLables();
        return true;
    }

    /** The locations of the start, the finish and the checkpoints that are set. */
    public List<Location> locations() {
        List<Location> out = new ArrayList<>();
        if (start != null) out.add(start.getLocation());
        if (finish != null) out.add(finish.getLocation());
        for (Checkpoint check : checkpoints) {
            if (check != null) out.add(check.getLocation());
        }
        return out;
    }

    /** True when the location is within {@link #FAR_DISTANCE} of one of the given locations in its world. */
    public static boolean nearAny(Location loc, List<Location> others) {
        for (Location other : others) {
            if (!isFar(other, loc)) {
                return true;
            }
        }
        return false;
    }
    
    private Checkpoint loadCheckpoint(JSONObject jCheck, String name) {
        Location loc = readLocation(jCheck, "location");
        if(loc!=null) {
            return new Checkpoint(loc, name, (String) jCheck.get("marker"));
        }
        else {
            return null;
        }
    }

    public Checkpoint getStart() {
        return start;
    }

    public Checkpoint getFinish() {
        return finish;
    }

    public LinkedList<Checkpoint> getCheckpoints() {
        return checkpoints;
    }
}
