package com.mcmiddleearth.minigames.testutil;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.jetbrains.annotations.NotNull;
import org.mockbukkit.mockbukkit.block.BlockMock;
import org.mockbukkit.mockbukkit.world.ChunkCoordinate;
import org.mockbukkit.mockbukkit.world.ChunkMock;
import org.mockbukkit.mockbukkit.world.Coordinate;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The world "world" for race tests, so a race runs in MockBukkit the way it runs on a server. Add it before the
 * first player, so that {@code server.getWorld("world")} is this world.
 * <p>
 * MockBukkit's plain world can't hold a race: placing a marker takes a PluginUtils {@code StoragePlotSnapshot},
 * which lists each chunk's tile entities ({@code ChunkMock#getTileEntities} is unimplemented), and the start cage
 * asks {@code Block#isPassable} (unimplemented in {@code BlockMock}). Here a chunk holds no tile entities, which is
 * true of a fresh mock world, and a block is passable when it is air. Everything else is MockBukkit's: blocks are
 * bedrock at y 0, grass up to y 4 and air above, and the world is 32 blocks high, so a chunk snapshot stays small.
 */
public class RaceWorld extends WorldMock {

    private static final int GRASS_HEIGHT = 4;

    private final Map<Coordinate, BlockMock> blocks = new HashMap<>();
    private final Map<ChunkCoordinate, ChunkMock> chunks = new HashMap<>();

    public RaceWorld() {
        super(Material.GRASS_BLOCK, 0, 32, GRASS_HEIGHT);
        setName("world");
    }

    @Override
    public @NotNull BlockMock getBlockAt(@NotNull Coordinate c) {
        return blocks.computeIfAbsent(c, this::newBlock);
    }

    private BlockMock newBlock(Coordinate c) {
        if (c.y >= getMaxHeight() || c.y < getMinHeight()) {
            throw new ArrayIndexOutOfBoundsException("y out of the world: " + c.y);
        }
        Material material = c.y == getMinHeight() ? Material.BEDROCK
                : c.y <= GRASS_HEIGHT ? Material.GRASS_BLOCK : Material.AIR;
        return new PassableWhenAir(material, new Location(this, c.x, c.y, c.z));
    }

    @Override
    public @NotNull ChunkMock getChunkAt(@NotNull ChunkCoordinate coordinate) {
        super.getChunkAt(coordinate); // MockBukkit records the chunk as loaded
        return chunks.computeIfAbsent(coordinate, c -> new NoTileEntities(this, c.getX(), c.getZ()));
    }

    /** The block's material now, read through the world. */
    public Material typeAt(int x, int y, int z) {
        return getBlockAt(x, y, z).getType();
    }

    private static final class PassableWhenAir extends BlockMock {
        private PassableWhenAir(Material material, Location location) {
            super(material, location);
        }

        @Override
        public boolean isPassable() {
            return getType().isAir();
        }
    }

    private static final class NoTileEntities extends ChunkMock {
        private NoTileEntities(World world, int x, int z) {
            super(world, x, z);
        }

        @Override
        public BlockState @NotNull [] getTileEntities() {
            return new BlockState[0];
        }

        @Override
        public BlockState @NotNull [] getTileEntities(boolean useSnapshot) {
            return new BlockState[0];
        }

        @Override
        public @NotNull Collection<BlockState> getTileEntities(@NotNull Predicate<? super Block> blockPredicate,
                                                               boolean useSnapshot) {
            return List.of();
        }
    }
}
