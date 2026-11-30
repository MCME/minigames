package com.mcmiddleearth.minigames.testutil;

import com.mcmiddleearth.minigames.text.LegacyText;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.title.TitlePart;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.jetbrains.annotations.NotNull;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A player who records the title parts and the client-side block changes sent to them, which a PlayerMock drops.
 * Titles are recorded part by part, the same way whether they were sent as a Bukkit {@code sendTitle} (PluginUtils'
 * TitleUtil) or as Adventure title parts: {@code "times 20/80/20"}, {@code "title §6FINISH"},
 * {@code "subtitle You are placed 1st."}. Coloured text is written with {@code §} codes.
 */
public class RecordingPlayer extends PlayerMock {

    private final List<String> titleParts = new ArrayList<>();
    private final List<BlockChange> blockChanges = new ArrayList<>();

    /** A block a client was told to show instead of the real one. */
    public record BlockChange(int x, int y, int z, Material shown) {
    }

    public RecordingPlayer(ServerMock server, String name, UUID uuid) {
        super(server, name, uuid);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void sendTitle(String title, String subtitle, int fadeIn, int stay, int fadeOut) {
        titleParts.add("times " + fadeIn + "/" + stay + "/" + fadeOut);
        if (title != null) {
            titleParts.add("title " + title);
        }
        if (subtitle != null) {
            titleParts.add("subtitle " + subtitle);
        }
    }

    @Override
    public <T> void sendTitlePart(@NotNull TitlePart<T> part, @NotNull T value) {
        if (part == TitlePart.TIMES) {
            Title.Times times = (Title.Times) value;
            titleParts.add("times " + ticks(times.fadeIn()) + "/" + ticks(times.stay()) + "/" + ticks(times.fadeOut()));
        } else if (part == TitlePart.TITLE) {
            titleParts.add("title " + LegacyText.toSection((Component) value));
        } else if (part == TitlePart.SUBTITLE) {
            titleParts.add("subtitle " + LegacyText.toSection((Component) value));
        }
    }

    private static long ticks(java.time.Duration duration) {
        return duration.toMillis() / 50;
    }

    @Override
    public void sendBlockChange(@NotNull Location loc, @NotNull BlockData block) {
        super.sendBlockChange(loc, block);
        blockChanges.add(new BlockChange(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ(), block.getMaterial()));
    }

    /** The title parts sent since the last call, which clears them. */
    public List<String> takeTitleParts() {
        List<String> out = new ArrayList<>(titleParts);
        titleParts.clear();
        return out;
    }

    /** The client-side block changes sent since the last call, which clears them. */
    public List<BlockChange> takeBlockChanges() {
        List<BlockChange> out = new ArrayList<>(blockChanges);
        blockChanges.clear();
        return out;
    }
}
