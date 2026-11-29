package com.mcmiddleearth.minigames.data;

import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Fix 1.20: every command that takes a file name refuses names that leave the folder. */
class SafeNameCommandsTest extends MiniGamesTest {

    private static final String REFUSED = "[MiniGames] Invalid file name.";

    private List<String> tree() throws IOException {
        try (Stream<Path> walk = Files.walk(dataFolder().getParent())) {
            return walk.map(p -> dataFolder().getParent().relativize(p).toString().replace('\\', '/')).sorted().toList();
        }
    }

    @Test
    void saveQuizWithTraversalNameIsRefused() throws IOException {
        PlayerMock manager = player("Mgr1");
        run(manager, "game create quiz q1");
        plainMessages(manager);
        List<String> before = tree();

        run(manager, "game savequiz ../../evil some description");

        assertTrue(plainMessages(manager).contains(REFUSED));
        assertEquals(before, tree());
    }

    @Test
    void loadAndSaveRaceWithTraversalNameAreRefused() throws IOException {
        PlayerMock manager = player("Mgr1");
        run(manager, "game create race r1");
        plainMessages(manager);
        List<String> before = tree();

        run(manager, "game saverace ../evil desc");
        run(manager, "game loadrace ../evil");

        assertEquals(List.of(REFUSED, REFUSED), plainMessages(manager));
        assertEquals(before, tree());
    }

    @Test
    void loadQuizWithTraversalNameIsRefused() throws IOException {
        Files.writeString(dataFolder().getParent().resolve("outside.json"), "{\"questions\":[]}");
        PlayerMock manager = player("Mgr1");
        run(manager, "game create quiz q1");
        plainMessages(manager);

        run(manager, "game loadquiz ../outside");

        assertEquals(List.of(REFUSED), plainMessages(manager));
    }

    @Test
    void deleteWithTraversalNameIsRefusedAndKeepsTheFile() throws IOException {
        Path outside = dataFolder().getParent().resolve("outside.json");
        Files.writeString(outside, "{}");
        PlayerMock staff = player("Staff1");

        run(staff, "game delete quiz ../outside");
        run(staff, "game delete race ../outside");
        run(staff, "game delete marker ../outside");

        assertEquals(List.of(REFUSED, REFUSED, REFUSED), plainMessages(staff));
        assertTrue(Files.exists(outside));
    }

    @Test
    void saveMarkerAndAssignMarkerWithTraversalNameAreRefused() throws IOException {
        PlayerMock manager = player("Mgr1");
        run(manager, "game create race r1");
        plainMessages(manager);
        List<String> before = tree();

        run(manager, "game savemarker ../evil");
        run(manager, "game marker ../evil start");

        assertEquals(List.of(REFUSED, REFUSED), plainMessages(manager));
        assertEquals(before, tree());
    }

    @Test
    void raceNameWithTraversalIsRefused() throws IOException {
        PlayerMock manager = player("Mgr1");
        List<String> before = tree();

        run(manager, "game create race ../../evil");
        run(manager, "game create hide a/b");

        assertEquals(List.of("[MiniGames] Invalid game name.", "[MiniGames] Invalid game name."), plainMessages(manager));
        assertTrue(plugin.games().byName("../../evil").isEmpty());
        assertEquals(before, tree());
    }
}
