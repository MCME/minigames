package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.tabCompleter.TabComplete;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every row of the 2.6.3 survey's section 6.4 that is still in the code (fix 1.19): bad or missing input is
 * answered with an error message and throws nothing.
 */
class BadInputTest extends MiniGamesTest {

    private static final String MISSING = "You're missing arguments for this command.";

    static Stream<Arguments> rows() {
        return Stream.of(
                // game type, second player joins, command, expected message
                Arguments.of("geo", true, "game round", MISSING),
                Arguments.of("geo", false, "game setrounds abc", "Not a number."),
                Arguments.of("hide", false, "game kick nobody", "No player with that name in the game."),
                Arguments.of("geo", false, "game warp g1", "This game has no warp location yet."),
                Arguments.of("race", false, "game warp g1 start", "This race has no start point yet."),
                Arguments.of("race", false, "game warp g1 finish", "This race has no finish point yet."),
                Arguments.of("race", false, "game tpstart", "This race has no start point yet."),
                Arguments.of("quiz", false, "game question edit 1", "You have to specify a valid question id"),
                Arguments.of("quiz", false, "game question remove 1", "You have to specify a valid question id"),
                Arguments.of("werewolf", true, "game eliminate Gone1", "That player is not online."),
                Arguments.of("werewolf", true, "game vote Gone1", "That player is not online."),
                Arguments.of("hide", false, "game ban Nobody1", "No player with that name."));
    }

    @ParameterizedTest(name = "{2}")
    @MethodSource("rows")
    void badInputIsAnsweredWithAMessage(String type, boolean secondPlayer, String command, String expected) {
        PlayerMock manager = player("Mgr1");
        run(manager, "game create " + type + " g1");
        if (secondPlayer) {
            PlayerMock second = player("Second1");
            run(second, "game join g1");
            if (command.contains("Gone1")) {
                PlayerMock gone = player("Gone1");
                run(gone, "game join g1");
                gone.disconnect();
            }
        }
        plainMessages(manager);

        assertDoesNotThrow(() -> run(manager, command));

        List<String> messages = plainMessages(manager);
        assertTrue(messages.stream().anyMatch(m -> m.contains(expected)), messages.toString());
    }

    @Test
    void restoreSignsWithABlockThatIsNoSignAnswersWithAnError() throws IOException {
        PlayerMock staff = player("Staff1");
        File file = new File(PluginData.getGeoGuessrRestoreDir(), "restoreGeo.yml");
        file.getParentFile().mkdirs();
        YamlConfiguration config = new YamlConfiguration();
        config.set("0.x", 5);
        config.set("0.y", 70);
        config.set("0.z", 5);
        for (int line = 0; line < 4; line++) {
            config.set("0." + line, "text");
        }
        config.save(file);
        plainMessages(staff);

        assertDoesNotThrow(() -> run(staff, "game restoresigns"));

        List<String> messages = plainMessages(staff);
        assertTrue(messages.stream().anyMatch(m -> m.contains("could not be restored")), messages.toString());
    }

    @Test
    void tabCompletingRoleinfoOutsideAWerewolfGameThrowsNothing() {
        PlayerMock manager = player("Mgr1");
        run(manager, "game create hide g1");
        TabComplete completer = new TabComplete();

        assertDoesNotThrow(() -> completer.onTabComplete(manager, server.getPluginCommand("game"), "game",
                new String[]{"roleinfo", ""}));
        assertDoesNotThrow(() -> completer.onTabComplete(server.getConsoleSender(), server.getPluginCommand("game"),
                "game", new String[]{"roleinfo", ""}));
    }
}
