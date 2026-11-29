package com.mcmiddleearth.minigames.data;

import com.mcmiddleearth.minigames.game.QuizGame;
import com.mcmiddleearth.minigames.quizQuestion.FreeQuestion;
import com.mcmiddleearth.minigames.testutil.LegacyReaders;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Fix 1.1: quiz files are written whole, and append stays only where it adds lines. */
class QuizFilesTest extends MiniGamesTest {

    private static final Path FIXTURES = Path.of("src", "test", "resources", "fixtures");

    private QuizGame quizGame(PlayerMock manager) {
        run(manager, "game create quiz q1");
        return (QuizGame) plugin.games().byName("q1").orElseThrow();
    }

    private static FreeQuestion free(int n) {
        return new FreeQuestion("Question " + n + "?", "Answer " + n, "abc");
    }

    @Test
    void savequizOverwriteLeavesOneDocument() throws Exception {
        PlayerMock manager = player("Mgr1");
        QuizGame game = quizGame(manager);
        game.addQuestion(free(1), -1);
        game.addQuestion(free(2), -1);

        run(manager, "game savequiz mine first description");
        File file = new File(PluginData.getQuestionDir(), "mine.json");
        assertEquals(2, LegacyReaders.quizQuestionCount(file.toPath()));

        // The overwrite the confirmation conversation ends in: the same call as QuizGameSave#confirmed.
        game.addQuestion(free(3), -1);
        game.saveQuestionsToJson(file, "second description");
        game.saveQuestionsToJson(file, "third description");

        assertEquals(3, LegacyReaders.quizQuestionCount(file.toPath()));
        assertEquals("third description", LegacyReaders.wholeFileDocument(file.toPath()).get("description"));
        try (Stream<Path> files = Files.list(file.toPath().getParent())) {
            assertTrue(files.noneMatch(p -> p.getFileName().toString().endsWith(".tmp")), "no temp file is left");
        }
    }

    @Test
    void submittedJsonStaysOneDocument() throws Exception {
        QuizGame submit = PluginData.getQuestionSubmitGame();
        submit.clearQuestions();
        File file = PluginData.getSubmittedQuestionsFile();
        // What CreateQuestionConversationFactory does after each submission.
        submit.addQuestion(free(1), -1);
        submit.saveQuestionsToJson(file, "Submitted quiz questions.");
        submit.addQuestion(free(2), -1);
        submit.saveQuestionsToJson(file, "Submitted quiz questions.");
        submit.addQuestion(free(3), -1);
        submit.saveQuestionsToJson(file, "Submitted quiz questions.");

        assertEquals(3, LegacyReaders.quizQuestionCount(file.toPath()));
        submit.clearQuestions();
    }

    @Test
    void stackedFileFromProdLoadsItsLastDocumentThroughTheCommand() throws Exception {
        Files.copy(FIXTURES.resolve("stacked-quiz.json"),
                PluginData.getQuestionDir().toPath().resolve("r2024_3_7.json"));
        PlayerMock manager = player("Mgr1");
        QuizGame game = quizGame(manager);
        plainMessages(manager);

        run(manager, "game loadquiz r2024_3_7");

        assertEquals(List.of("[MiniGames] Questions loaded from file."), plainMessages(manager));
        assertEquals(3, game.countQuestions());
    }

    @Test
    void acceptQuestionsAppendsLinesToTable() throws Exception {
        Path table = PluginData.getQuestionDataTable().toPath();
        Files.copy(FIXTURES.resolve("questionTable.dat"), table, StandardCopyOption.REPLACE_EXISTING);
        List<String> before = Files.readAllLines(table);
        PlayerMock manager = player("Mgr1");
        QuizGame game = quizGame(manager);
        game.addQuestion(free(1), -1);
        game.addQuestion(free(2), -1);

        game.saveQuestionsToDataFile(table.toFile());

        List<String> after = Files.readAllLines(table);
        assertEquals(before.size() + 2, after.size());
        assertEquals(before, after.subList(0, before.size()));
        assertTrue(after.get(before.size()).endsWith("Question 1?;Answer 1"), after.get(before.size()));
        assertTrue(after.get(before.size() + 1).endsWith("Question 2?;Answer 2"), after.get(before.size() + 1));
    }

    @Test
    void editedTableQuestionsRewriteTheTableWholeWithoutTmpFile() throws Exception {
        Path table = PluginData.getQuestionDataTable().toPath();
        Files.copy(FIXTURES.resolve("questionTable.dat"), table, StandardCopyOption.REPLACE_EXISTING);
        List<String> before = Files.readAllLines(table);
        PlayerMock manager = player("Mgr1");
        QuizGame game = quizGame(manager);
        game.loadQuestionsFromDataFile(table.toFile(), new ArrayList<>(List.of(2)));
        game.getQuestions().get(0).setQuestion("Edited question?");
        game.addQuestion(free(9), -1);

        game.saveQuestionsToDataFile(table.toFile());

        List<String> after = Files.readAllLines(table);
        assertEquals(before.size() + 1, after.size());
        assertEquals(before.get(0), after.get(0));
        assertTrue(after.get(1).contains("Edited question?"), after.get(1));
        assertEquals(before.subList(2, before.size()), after.subList(2, before.size()));
        try (Stream<Path> files = Files.list(table.getParent())) {
            assertTrue(files.noneMatch(p -> p.getFileName().toString().endsWith(".tmp")));
        }
    }
}
