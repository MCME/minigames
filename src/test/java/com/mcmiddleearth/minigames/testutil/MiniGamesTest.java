package com.mcmiddleearth.minigames.testutil;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.game.MapVisibility;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import org.bukkit.plugin.InvalidDescriptionException;
import org.bukkit.plugin.PluginDescriptionFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Base class for MiniGames tests: mocks a server, loads the plugin and unmocks afterwards. */
public abstract class MiniGamesTest {

    protected ServerMock server;
    protected MiniGamesPlugin plugin;

    /**
     * Dynmap is absent in tests, and PluginUtils logs "Dynmap not found" for every hide and show; the games get this
     * map instead (R35 p). A test that looks at the map calls hands a game its own.
     */
    private static final class NoMap implements MapVisibility {
        @Override
        public void hide(Player player) {
        }

        @Override
        public void show(Player player) {
        }
    }

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        seedDataFolder();
        plugin = MockBukkit.load(MiniGamesPlugin.class);
        plugin.setMapVisibilityForTests(new NoMap());
    }

    @AfterEach
    void tearDown() {
        // the plugin's logger is shared by name with every later test class; left silent, it would hide their output
        boolean loggerLeftAsItWas = plugin.getLogger().getUseParentHandlers();
        MockBukkit.unmock();
        assertTrue(loggerLeftAsItWas, "the test left the plugin's logger silenced: capture it with LogCapture");
    }

    /**
     * Ends this server and starts a new one with a new plugin instance, as a restart or a {@code /reload} does: the
     * classes stay loaded, so only what the plugin keeps in static fields would survive.
     */
    protected void restartOnANewServer() {
        MockBukkit.unmock();
        server = MockBukkit.mock();
        seedDataFolder();
        plugin = MockBukkit.load(MiniGamesPlugin.class);
        plugin.setMapVisibilityForTests(new NoMap());
    }

    /**
     * The id the scheduler gives the next task. Every task it makes, sync or async, run or cancelled since, takes the
     * next id, so {@code nextTaskId()} before and after a call differ by 1 exactly when the call scheduled nothing.
     * A count of pending tasks can't tell: a call that cancels one task and makes another leaves it the same.
     */
    protected int nextTaskId() {
        org.bukkit.scheduler.BukkitTask probe = server.getScheduler().runTaskLater(probeOwner(), () -> { }, 1_000_000L);
        probe.cancel();
        return probe.getTaskId();
    }

    private org.bukkit.plugin.Plugin probeOwner() {
        org.bukkit.plugin.Plugin owner = server.getPluginManager().getPlugin("TaskIdProbe");
        return owner != null ? owner : MockBukkit.createMockPlugin("TaskIdProbe");
    }

    /**
     * Puts the repo's questionCategories.dat into the data folder before the plugin enables, so tests start the way a
     * server with a normal install does: the plugin logs a SEVERE with a stack trace for a missing file, and does
     * that once per enable. MockBukkit names the data folder {@code <temp dir>/<name>-<version>}, so it is known
     * before the load.
     */
    private void seedDataFolder() {
        try (InputStream yml = MiniGamesTest.class.getResourceAsStream("/plugin.yml")) {
            PluginDescriptionFile description = new PluginDescriptionFile(yml);
            String fullName = description.getName() + "-" + description.getVersion();
            Path dataFolder = server.getPluginManager().getParentTemporaryDirectory().toPath().resolve(fullName);
            Path categories = dataFolder.resolve("QuizQuestions").resolve("questionCategories.dat");
            Files.createDirectories(categories.getParent());
            Files.copy(Path.of("src", "test", "resources", "fixtures", "questionCategories.dat"), categories);
            beforeEnable(dataFolder);
        } catch (IOException | InvalidDescriptionException e) {
            throw new UncheckedIOException(new IOException("Could not seed the data folder", e));
        }
    }

    /** Hook for a test class to put files into the data folder before the plugin enables. */
    protected void beforeEnable(Path dataFolder) throws IOException {
    }

    /** An op player in the world "world". */
    protected PlayerMock player(String name) {
        PlayerMock player = server.addPlayer(name);
        World world = server.getWorld("world");
        player.setLocation(world.getSpawnLocation());
        player.setOp(true);
        return player;
    }

    /** A player who has only minigames.user. */
    protected PlayerMock user(String name) {
        PlayerMock player = server.addPlayer(name);
        World world = server.getWorld("world");
        player.setLocation(world.getSpawnLocation());
        player.setOp(false);
        player.addAttachment(plugin, "minigames.user", true);
        return player;
    }

    /** Runs a command line such as "game create race r1" as the sender. */
    protected boolean run(CommandSender sender, String line) {
        return server.dispatchCommand(sender, line);
    }

    /** Drains the player's chat queue into plain text. */
    protected List<String> plainMessages(PlayerMock player) {
        List<String> out = new ArrayList<>();
        Component component;
        while ((component = player.nextComponentMessage()) != null) {
            out.add(PlainTextComponentSerializer.plainText().serialize(component));
        }
        return out;
    }

    protected Path dataFolder() {
        return plugin.getDataFolder().toPath();
    }

    /** Copies src/test/resources/&lt;resourceDir&gt; into the plugin's data folder. */
    protected void copyFixture(String resourceDir) {
        Path source = Path.of("src", "test", "resources", resourceDir);
        Path target = dataFolder();
        try (Stream<Path> walk = Files.walk(source)) {
            for (Path path : (Iterable<Path>) walk::iterator) {
                Path destination = target.resolve(source.relativize(path).toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(destination);
                } else {
                    Files.createDirectories(destination.getParent());
                    Files.copy(path, destination, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
