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
import com.mcmiddleearth.minigames.data.AtomicFiles;
import com.mcmiddleearth.minigames.data.FileNames;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.pluginutil.BlockUtil;
import com.mcmiddleearth.pluginutil.plotStoring.IStoragePlot;
import com.mcmiddleearth.pluginutil.plotStoring.InvalidRestoreDataException;
import com.mcmiddleearth.pluginutil.plotStoring.MCMEPlotFormat;
import com.mcmiddleearth.pluginutil.plotStoring.StoragePlotSnapshot;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Sign;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.entity.Entity;

import java.io.*;
import java.util.*;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 *
 * @author Eriol_Eandur
 */
public class Checkpoint implements IStoragePlot {
    
    private Location location;
    private Location lowCorner;
    private Location highCorner;
    
    private static File restoreDir() { return new File(PluginData.getRaceDir(),"restoreData"); }
    private static File markerDir() { return new File(PluginData.getRaceDir(),"markerData"); }

    /** The marker file of that name, or empty when the name is not a plain file name (fix 1.20). */
    private static Optional<File> markerFile(String name) {
        return FileNames.resolve(markerDir(), name, markerExt);
    }
    
    private static final String restoreExt = "res";
    private static final String restoreEntityExt = "ent";
    private static final String markerExt = "mkr";
    
    private String name;
    
    private String label1 = "";
    private String label2 = "";
    
    private List<BlockState> marker = new ArrayList<>();
    
    private List<Location> checkLocList = new ArrayList<>();
    
    private String markerName = defaultMarker;
    private static final String defaultMarker = "default";
    
    public Checkpoint(Location loc, String name, String markerName) {
        this(loc, name);
        try {
            setMarker(markerName,false);
        } catch (FileNotFoundException ex) {
            try {
                setMarker(defaultMarker,false);
            } catch (FileNotFoundException ex1) {
                Logger.getLogger(Checkpoint.class.getName()).log(Level.SEVERE, "Default marker not found.", ex1);
            }
        }
    }

    /**
     * Makes a checkpoint without placing its marker, for tests: MockBukkit can't take the chunk snapshot that
     * placing needs. {@link #loadMarkerFromFile()} is then called directly.
     */
    static Checkpoint withoutPlacing(Location loc, String name, String markerName) {
        Checkpoint checkpoint = new Checkpoint(loc, name);
        checkpoint.markerName = markerName;
        return checkpoint;
    }

    private Checkpoint(Location loc, String name) {
        this.location = loc;
        this.name = name;
    }

    int markerBlockCount() {
        return marker.size();
    }

    public boolean isCheckLocation(Location loc) {
        for(Location search : checkLocList) {
            if(Objects.equals(loc.getWorld(), search.getWorld()) && loc.distance(search)<2) {
                return true;
            }
        }
        return false;
    }
    
    public void setLabel(String race, String checkpoint) {
        label1 = race;
        label2 = checkpoint;
        refreshLabel();
    }
    
    private void refreshLabel() {
        for(BlockState state: marker) {
            if(isWallSign(state.getBlockData()) || isSign(state.getBlockData())) {
                Sign sign = (Sign) state.getBlock().getState();
                sign.setLine(1, label1);
                sign.setLine(2, label2);
                sign.update(true, false);
            }
        }
    }
    
    public final void setMarker(String name) throws FileNotFoundException {
        setMarker(name,true);
    }
    
    private final void setMarker(String name, boolean removeOldMarker) throws FileNotFoundException {
        if(name != null) {
            if(markerFile(name).isEmpty()) {
                throw new FileNotFoundException(name+".mkr is not a valid marker name.");
            }
            if(! markerFile(markerName).map(File::exists).orElse(false)) {
                throw new FileNotFoundException(markerName+".mkr file not found.");
            }
            markerName = name;
        }
        else {
            markerName = defaultMarker;
        }
        if(removeOldMarker) {
            removeMarker();
        }
        placeMarker();
    }
    
    public void setLocation(Location loc) {
        removeMarker();
        location = loc;
        placeMarker();
    }
    
    public void delete() {
        removeMarker();
    }
    
    private void placeMarker() {
        if(!restoreDir().exists()) {
            restoreDir().mkdir();
        }
        Optional<File> restoreName = FileNames.resolve(restoreDir(), name, restoreExt);
        if(restoreName.isEmpty()) {
            MiniGamesPlugin.getPluginInstance().getLogger().log(Level.SEVERE,
                    "Checkpoint name '"+name+"' is not a valid file name. No marker was placed.");
            return;
        }
        File restoreFile = restoreName.get();
        if(restoreFile.exists()) {
            Logger.getLogger(Checkpoint.class.getName()).log(Level.SEVERE, "RestoreFile already exists.");
            return;
        }
        try {
            if(!loadMarkerFromFile()) {
                return;
            }
            lowCorner = null;
            highCorner = null;
            for(BlockState state: marker) {
                if(lowCorner==null) {
                    lowCorner = state.getLocation().clone();
                    highCorner = state.getLocation().clone();
                }
                if(state.getX()<lowCorner.getBlockX()) lowCorner.setX(state.getX());
                if(state.getY()<lowCorner.getBlockY()) lowCorner.setY(state.getY());
                if(state.getZ()<lowCorner.getBlockZ()) lowCorner.setZ(state.getZ());
                if(state.getX()>highCorner.getBlockX()) highCorner.setX(state.getX());
                if(state.getY()>highCorner.getBlockY()) highCorner.setY(state.getY());
                if(state.getZ()>highCorner.getBlockZ()) highCorner.setZ(state.getZ());
//Logger.getGlobal().info("Low: "+lowCorner.getBlockX()+" "+lowCorner.getBlockY()+" "+lowCorner.getBlockZ());
//Logger.getGlobal().info("Low: "+highCorner.getBlockX()+" "+highCorner.getBlockY()+" "+highCorner.getBlockZ());
            }
        } catch (FileNotFoundException ex) {
            Logger.getLogger(Checkpoint.class.getName()).log(Level.SEVERE, "placing Marker failed: marker file not found.", ex);
            return;
        }
        StoragePlotSnapshot snapshot = new StoragePlotSnapshot(this);
        try(DataOutputStream outStream = new DataOutputStream(
                                        new BufferedOutputStream(
                                        new GZIPOutputStream(
                                        new FileOutputStream(restoreFile))))) {
            new MCMEPlotFormat().save(this, outStream, snapshot);
            outStream.flush();
        } catch (IOException ex) {
            Logger.getLogger(Checkpoint.class.getName()).log(Level.SEVERE, "saving restore data failed.", ex);
            return;
        }
        /*List<Object> objects = new ArrayList<>();
        for(BlockState blockState: marker) {
            Block block = blockState.getBlock();
            objects.add(block);
        }
        List<Entity> nearEntities = getNearEntities(Painting.class);
        nearEntities.addAll(getNearEntities(ItemFrame.class));
        nearEntities.addAll(getNearEntities(ArmorStand.class));
        objects.addAll(nearEntities);
        try {
            BlockUtil.store(restoreFile, objects);
        } catch (IOException ex) {
            Logger.getLogger(Checkpoint.class.getName()).log(Level.SEVERE, "Error at saving restore data", ex);
            return;
        }
        for(Entity entity: nearEntities) {
            entity.remove();
        }*/
        for(BlockState blockState : marker) {
            if (!isSign(blockState.getBlockData()) && !isWallSign(blockState.getBlockData())
                    && !blockState.getType().equals(Material.WALL_TORCH)) {
                blockState.update(true, false);
            }
        }
        for(BlockState blockState : marker) {
            if(isSign(blockState.getBlockData())
                    || isWallSign(blockState.getBlockData())
                    || blockState.getType().equals(Material.WALL_TORCH)) {
                blockState.update(true, false);
            }
        }
        refreshLabel();
    }
    
    private void removeMarker() {
//Logger.getGlobal().info("remove Marker");
        Optional<File> restoreName = FileNames.resolve(restoreDir(), name, restoreExt);
        if(restoreName.isEmpty()) {
            MiniGamesPlugin.getPluginInstance().getLogger().log(Level.SEVERE,
                    "Checkpoint name '"+name+"' is not a valid file name. Nothing was restored.");
            return;
        }
        File restoreFile = restoreName.get();
        if(!restoreFile.exists()) {
            Logger.getLogger(Checkpoint.class.getName()).log(Level.SEVERE, "RestoreFile is missing.");
            return;
        }
        try(DataInputStream in = new DataInputStream(
                                new BufferedInputStream(
                                new GZIPInputStream(
                                new FileInputStream(restoreFile))))) {
            new MCMEPlotFormat().load(in);
//Logger.getGlobal().info("done");
            restoreFile.delete();
        } catch (IOException | InvalidRestoreDataException ex) {
            Logger.getLogger(Checkpoint.class.getName()).log(Level.SEVERE, "Failed to restore blocks when removing marker!", ex);
        }
        /*for(BlockState state : marker) {
            if(isSign(state.getBlockData())
                    || isWallSign(state.getBlockData())
                    || state.getType().equals(Material.TORCH)) {
                state.setType(Material.AIR);
                state.update(true, false);
            }
        }
        try {
            BlockUtil.restore(restoreFile, new ArrayList<>(), new ArrayList<>(),true);
            restoreFile.delete();
        } catch (IOException | InvalidConfigurationException ex) {
            Logger.getLogger(Checkpoint.class.getName()).log(Level.SEVERE, "Error at removing marker", ex);
        }*/
    }

    private static void addNewEntity(List<Entity> entityList, Entity newEntity) {
        for(Entity search: entityList) {
            if(newEntity.getUniqueId().equals(search.getUniqueId())) {
                return;
            }
        }
        entityList.add(newEntity);
    }
    
    private List<Entity> getNearEntities(Class entityClass) {
        List<Entity> entityList = new ArrayList<>();
        List<Entity> nearEntities = new ArrayList<>();
        entityList.addAll(location.getWorld().getEntitiesByClass(entityClass));
        for(Entity entity: entityList) {
            for(BlockState markerBlock: marker) {
                if(entity.getLocation().distance(markerBlock.getLocation())<2.1) {
                    addNewEntity(nearEntities,entity);
                }
            }
        }
        return nearEntities;
    }
    
    /**
     * Reads the marker file and builds the blocks to place. Returns false, after one ERROR line naming the file,
     * when the file can't be read: a pre-1.13 file with legacy lines, an empty or garbled one. Such a file is
     * never rewritten, and nothing is placed.
     */
    boolean loadMarkerFromFile() throws FileNotFoundException{
//Logger.getGlobal().info("load marker");
        File file = markerFile(markerName).orElseThrow(
                () -> new FileNotFoundException(markerName+".mkr is not a valid marker name."));
        List<BlockState> checkTemp = new ArrayList<>();
        if(!file.exists()) {
            throw new FileNotFoundException(markerName+".mkr file not found.");
        }
        FileReader fw = null;
        Scanner scanner = null;
        try {
            fw = new FileReader(file);
            scanner = new Scanner(fw);
                marker.clear();
                checkLocList.clear();
                double yaw = readYaw(scanner);
                double originalYaw = yaw;
                BlockRotation rotation = getRotation(yaw);
                if(rotation.isDiagonal()) {
                    Optional<File> diagonalFile = markerFile(markerName+"_d").filter(File::exists);
                    if(diagonalFile.isPresent()) {
                        file = diagonalFile.get();
                        marker.clear();
                        scanner.close();
                        fw.close();
                        fw = new FileReader(file); 
                        scanner = new Scanner(fw);
                        double diagonalYaw = readYaw(scanner);
                        originalYaw = diagonalYaw;
                        rotation = getRotation(diagonalYaw);
                    }
                }
                if(rotation.isDiagonal()) {
                    rotation = rotation.subtractRotation(BlockRotation.HALF_RIGHT);
                }
                while(scanner.hasNext()) {
                    int x = scanner.nextInt();
                    int y = scanner.nextInt();
                    int z = scanner.nextInt();
                    String data = scanner.next();
                    String dv = scanner.nextLine();
                    BlockData blockData;
                    try {
                        blockData = Bukkit.getServer().createBlockData(data);
                    } catch(IllegalArgumentException ex) {
                        //Pre-1.13 marker lines (material name plus data value) are no longer converted.
                        //The IOException goes to the catch below, which logs it. The file is never rewritten.
                        throw new IOException("unreadable block line \""+data+"\" (a pre-1.13 marker?)", ex);
                    }
                    BlockData originalData = blockData.clone();
                    Material type = blockData.getMaterial();
                    if (type != null) {
                        if(type.equals(Material.NETHERRACK)) {
                            Block block;
                            switch (rotation) {
                                case RIGHT:
                                    addCheckIfAir(-z, y, x);
                                    block = location.getBlock().getRelative(-z, y, x);
                                    break;
                                case TURN_AROUND:
                                    addCheckIfAir(-x, y, -z);
                                    block = location.getBlock().getRelative(-x, y, -z);
                                   break;
                                case LEFT:
                                    addCheckIfAir(z, y, -x);
                                    block = location.getBlock().getRelative(z, y, -x);
                                    break;
                                default:
                                    addCheckIfAir(x, y, z);
                                    block = location.getBlock().getRelative(x, y, z);
                                    break;
                            }
                            BlockState state = block.getState();
                            state.setType(Material.NETHERRACK);
                            checkTemp.add(state);
                        } else if(!type.equals(Material.PRISMARINE)) {
                            Block block;
                            switch (rotation) {
                                case RIGHT:
                                    block = location.getBlock().getRelative(-z, y, x);
                                    break;
                                case TURN_AROUND:
                                    block = location.getBlock().getRelative(-x, y, -z);
                                    break;
                                case LEFT:
                                    block = location.getBlock().getRelative(z, y, -x);
                                    break;
                                default:
                                    block = location.getBlock().getRelative(x, y, z);
                                    break;
                            }
//Logger.getGlobal().info("state: "+block.getBlockData().toString());

                            if (isWallSign(blockData)) {
//Logger.getGlobal().info("Sign: "+((WallSign) blockData).getFacing());
                                blockData = adaptData(((WallSign) blockData).getFacing(), null, blockData, rotation, new BlockFace[]{BlockFace.SOUTH, BlockFace.WEST, BlockFace.NORTH, BlockFace.EAST});
                            } else if (type.equals(Material.WALL_TORCH)) {
                                blockData = adaptData(((Directional) blockData).getFacing(), null, blockData, rotation, new BlockFace[]{BlockFace.SOUTH, BlockFace.WEST, BlockFace.NORTH, BlockFace.EAST});
                            }else if (type.equals(Material.SANDSTONE_STAIRS)
                                    || type.equals(Material.ACACIA_STAIRS)
                                    || type.equals(Material.DARK_OAK_STAIRS)
                                    || type.equals(Material.RED_SANDSTONE_STAIRS)
                                    || type.equals(Material.QUARTZ_STAIRS)
                                    || type.equals(Material.JUNGLE_STAIRS)
                                    || type.equals(Material.BIRCH_STAIRS)
                                    || type.equals(Material.NETHER_BRICK_STAIRS)
                                    || type.equals(Material.COBBLESTONE_STAIRS)
                                    || type.equals(Material.SPRUCE_STAIRS)
                                    || type.equals(Material.OAK_STAIRS)
                                    || type.equals(Material.BRICK_STAIRS)) {
                                BlockFace face = ((Stairs) blockData).getFacing();
                                Bisected.Half half = ((Stairs) blockData).getHalf();
                                if (face == BlockFace.NORTH || face == BlockFace.EAST || face == BlockFace.SOUTH || face == BlockFace.WEST) {
                                    if (half == Bisected.Half.BOTTOM) {
                                        blockData = adaptData(((Stairs) blockData).getFacing(), Bisected.Half.BOTTOM, blockData, rotation, new BlockFace[]{BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST});
                                    } else if (half == Bisected.Half.TOP) {
                                        blockData = adaptData(((Stairs) blockData).getFacing(), Bisected.Half.TOP, blockData, rotation, new BlockFace[]{BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST});
                                    }
                                }
                            }

                            BlockState state = block.getState();
                            state.setBlockData(blockData);
                            marker.add(state);
                            state = block.getState();
                            state.setBlockData(originalData);
                            checkTemp.add(state);
                        }
                    }
                }
            return true;
        } catch (IOException | NoSuchElementException ex) {
            marker.clear();
            checkLocList.clear();
            MiniGamesPlugin.getPluginInstance().getLogger().log(Level.SEVERE, "Marker file "+file.getName()
                    +" could not be loaded and was not changed: "+ex.getMessage());
            return false;
        } finally {
            if(scanner!=null) {
                scanner.close();
            }
            if(fw!=null) {
                try {
                    fw.close();
                } catch (IOException ignored) {
                    // nothing left to read
                }
            }
        }
    }
    
    private void addCheckIfAir(double x, double y, double z) {
        Location loc = new Location(location.getWorld(), location.getX()+x,
                                                 location.getY()+y,
                                                 location.getZ()+z,
                                                 location.getYaw(),
                                                 location.getPitch());
        if(loc.getBlock().isEmpty()) {
            checkLocList.add(loc);
        }
    }
    
    private static double readYaw(Scanner scanner) {
        if(!scanner.hasNextInt()) {
            scanner.next();
            String str = scanner.nextLine();
            return Double.parseDouble(str);
        }
        return 0;
    }
    
    private BlockData adaptData(BlockFace face, Bisected.Half half, BlockData data, BlockRotation rotation, BlockFace[] dataValues) {
        int dataIndex=-1;

        for(int i=0; i<4; i++) {
            if(dataValues[i] == face) {
                dataIndex = i;
            break;
            }
        }

        if(dataIndex == -1) {
            return data;
        }
        switch(rotation) {
            case RIGHT:
                dataIndex++;
                break;
            case TURN_AROUND:
                dataIndex+=2;
                break;
            case LEFT:
                dataIndex+=3;
                break;
            default:
        }
        if(dataIndex>3) {
            dataIndex-=4;
        }

        ((Directional) data).setFacing(dataValues[dataIndex]);

        if (half != null) {
            ((Stairs) data).setHalf(half);
        }

        return data;
    }
    
    private BlockRotation getRotation(double savedYaw) {
        double rotation = location.getYaw()-savedYaw;
        return BlockRotation.getBlockRotation(rotation);
    }
    
    public static void saveMarkerToFile(Location loc, String markerName, boolean overwrite) throws IOException  {
        if(!markerDir().exists()) {
            markerDir().mkdir();
        }
        File file = markerFile(markerName).orElseThrow(
                () -> new IOException("Invalid marker file name: "+markerName));
        if(file.exists() && !overwrite) {
            Logger.getLogger(Checkpoint.class.getName()).log(Level.SEVERE, "MarkerFile already exisits.");
            throw new FileNotFoundException(markerName+"."+markerExt+" already exists.");
        }

        StringBuilder out = new StringBuilder();
        {
                out.append("YAW ").append(loc.getYaw()).append('\n');

                for(int i = -CheckpointManager.NEAR_DISTANCE;
                        i< CheckpointManager.NEAR_DISTANCE; i++) {
                    for(int j = -CheckpointManager.NEAR_DISTANCE;
                            j< CheckpointManager.NEAR_DISTANCE; j++) {
                        for(int k = -CheckpointManager.NEAR_DISTANCE;
                                k< CheckpointManager.NEAR_DISTANCE; k++) {
                            Block block = loc.getBlock().getRelative(i,j,k);
                            if(!block.isEmpty()) {
                                out.append(i).append(' ').append(j).append(' ').append(k).append(' ')
                                   .append(block.getBlockData().getAsString()).append('\n');
                            }
                        }
                    }
                }
        }
        AtomicFiles.writeString(file.toPath(), out.toString());
    }
    
    /** Restores the blocks of every race marker left over from the last run (fix 1.2): see {@link RestoreCleanup}. */
    public static void cleanup() {
        RestoreCleanup.run(restoreDir(), MiniGamesPlugin.getPluginInstance().getLogger());
    }
    
    public static boolean markerExists(String filename) {
        return markerFile(filename).map(File::exists).orElse(false);
    }
    
    public void addIfNotInMarker(List<Location> list, Location loc) {
        for(Location search: checkLocList) {
            if(BlockUtil.isSameBlock(loc,search) 
                || BlockUtil.isSameBlock(loc, search.getBlock()
                                                     .getRelative(0,1,0).getLocation())) {
                return;
            }
        }
        for(BlockState search: marker) {
            if(BlockUtil.isSameBlock(loc,search.getLocation())) {
                return;
            }
        }
        for(Location search: list) {
            if(BlockUtil.isSameBlock(loc,search)) {
                return;
            }
        }
        list.add(loc);
    }

    private Boolean isWallSign(BlockData blockData) {
        return blockData instanceof org.bukkit.block.data.type.WallSign;
    }

    private Boolean isSign(BlockData blockData) {
        return blockData instanceof org.bukkit.block.data.type.Sign;
    }

    public Location getLocation() {
        return location;
    }

    public static File getMarkerDir() {
        return markerDir();
    }

    public static String getMarkerExt() {
        return markerExt;
    }

    public List<Location> getCheckLocList() {
        return checkLocList;
    }

    public String getMarkerName() {
        return markerName;
    }

    @Override
    public World getWorld() {
        return location.getWorld();
    }

    @Override
    public Location getLowCorner() {
        return lowCorner;
    }

    @Override
    public Location getHighCorner() {
        return highCorner;
    }

    @Override
    public boolean isInside(Location location) {
        return location.getWorld()!=null && location.getWorld().equals(getWorld())
                && location.getBlockX() >= getLowCorner().getBlockX()
                && location.getBlockY() >= getLowCorner().getBlockY()
                && location.getBlockZ() >= getLowCorner().getBlockZ()
                && location.getBlockX() <= getHighCorner().getBlockX()
                && location.getBlockY() <= getHighCorner().getBlockY()
                && location.getBlockZ() <= getHighCorner().getBlockZ();

    }
}

