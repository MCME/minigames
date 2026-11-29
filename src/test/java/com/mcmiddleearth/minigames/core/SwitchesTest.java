package com.mcmiddleearth.minigames.core;

import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.game.GameType;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SwitchesTest extends MiniGamesTest {

    /** Switch order of the rows below: the enum order. */
    private static final Switch[] ORDER = Switch.values();

    static Stream<Arguments> table() {
        return Stream.of(
                row(GameType.HIDE_AND_SEEK, "hide", "FFFTTTTTTFTT"),
                row(GameType.RACE,          "race", "FFFTTTFTTFTT"),
                row(GameType.LORE_QUIZ,     "quiz", "TTFTTTTTTFTT"),
                row(GameType.GEO_GUESSR,    "geo",  "FFFTTTFTTFTT"),
                row(GameType.MANHUNT,       "manhunt", "FFFTTTTTTFTT"),
                row(GameType.WEREWOLF,      "werewolf", "TFFTTTTTTFTT"));
    }

    private static Arguments row(GameType type, String command, String values) {
        return Arguments.of(type, command, values);
    }

    @ParameterizedTest
    @MethodSource("table")
    void defaultsMatchTheFirstGameAfterBoot(GameType type, String command, String expected) {
        assertEquals(12, ORDER.length);
        Switches defaults = Switches.defaultsFor(type);
        for (int i = 0; i < ORDER.length; i++) {
            assertEquals(expected.charAt(i) == 'T', defaults.get(ORDER[i]), type + " " + ORDER[i]);
        }
    }

    @ParameterizedTest
    @MethodSource("table")
    void gameHasTheTableValuesAfterConstruction(GameType type, String command, String expected) {
        run(player("M"), "game create " + command + " g1");
        AbstractGame game = plugin.games().byName("g1").orElseThrow();
        for (int i = 0; i < ORDER.length; i++) {
            assertEquals(expected.charAt(i) == 'T', game.switches().get(ORDER[i]), type + " " + ORDER[i]);
        }
    }

    @org.junit.jupiter.api.Test
    void keysAreTheOldMapKeys() {
        assertEquals("privat", Switch.PRIVATE.key());
        assertEquals("flight", Switch.FLIGHT.key());
        assertEquals("points", Switch.POINTS.key());
    }
}
