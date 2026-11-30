package com.mcmiddleearth.minigames.data;

import com.mcmiddleearth.minigames.game.QuizGame;
import com.mcmiddleearth.minigames.input.DialogResponse;
import com.mcmiddleearth.minigames.input.DialogView;
import com.mcmiddleearth.minigames.input.FakeDialogPort;
import com.mcmiddleearth.minigames.quizQuestion.FreeQuestion;
import com.mcmiddleearth.minigames.quizQuestion.SingleChoiceQuestion;
import com.mcmiddleearth.minigames.testutil.LegacyReaders;
import com.mcmiddleearth.minigames.testutil.LogCapture;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
        QuizGame submit = plugin.submissions();
        submit.clearQuestions();
        File file = PluginData.getSubmittedQuestionsFile();
        // What 2.6.3 did after each submission: save the whole submit quiz.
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

        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            run(manager, "game loadquiz r2024_3_7");
            assertEquals(List.of("Submission file r2024_3_7.json holds 3 complete JSON documents. Loading the "
                    + "questions of all of them."), warnings(log));
        }

        assertEquals(List.of("[MiniGames] Questions loaded from file."), plainMessages(manager));
        assertEquals(3, game.countQuestions());
    }

    /** What the plugin logged at WARNING or above: asserted by each test that causes it, so none reaches the output. */
    private static List<String> warnings(LogCapture log) {
        return log.messagesAtLeast(Level.WARNING);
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

    /**
     * R35 (b): a question from a 2.6.3-era submission or review file can hold a ';' or a line break, which would
     * split its line of the table. acceptquestions names those questions, saves nothing, and the table stays as it
     * was.
     */
    @Test
    void acceptRefusesQuestionsTheTableCantHold() throws Exception {
        Path table = PluginData.getQuestionDataTable().toPath();
        Files.copy(FIXTURES.resolve("questionTable.dat"), table, StandardCopyOption.REPLACE_EXISTING);
        byte[] before = Files.readAllBytes(table);
        FakeDialogPort dialogs = new FakeDialogPort();
        plugin.setDialogPortForTests(dialogs);
        PlayerMock manager = player("Mgr1");
        QuizGame game = quizGame(manager);
        game.addQuestion(free(1), -1);
        game.addQuestion(new FreeQuestion("Who; or what?", "A", "abc"), -1);
        game.addQuestion(free(3), -1);
        game.addQuestion(new SingleChoiceQuestion("Which?", new String[] {"a", "b\nc", "d", "e"}, "A", "abc"), -1);
        run(manager, "game acceptquestions");
        plainMessages(manager);

        dialogs.yes(manager);

        assertEquals(List.of("[MiniGames] Questions 2, 4 hold a ';' or a line break, which the question table "
                + "can't store. Edit or remove them, then accept again. Nothing was saved."), plainMessages(manager));
        assertArrayEquals(before, Files.readAllBytes(table));
    }

    /** R35 (b): whoever calls it, a line break never reaches questionTable.dat. */
    @Test
    void aQuestionWithALineBreakIsNeverWrittenToTheTable() throws Exception {
        Path table = PluginData.getQuestionDataTable().toPath();
        Files.copy(FIXTURES.resolve("questionTable.dat"), table, StandardCopyOption.REPLACE_EXISTING);
        byte[] before = Files.readAllBytes(table);
        QuizGame game = quizGame(player("Mgr1"));
        game.addQuestion(free(1), -1);
        game.addQuestion(new FreeQuestion("Q?", "line\r\nbreak", "abc"), -1);

        assertThrows(IllegalStateException.class, () -> game.saveQuestionsToDataFile(table.toFile()));
        assertArrayEquals(before, Files.readAllBytes(table));
    }

    private Path tableWithALatin1Byte() throws Exception {
        Path table = PluginData.getQuestionDataTable().toPath();
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        for (int i = 1; i <= 5; i++) {
            String line = "abc;3;Question " + i + (i == 3 ? " caf" : "?") + (i == 3 ? "" : ";c1;c2;c3;c4;B");
            bytes.write(line.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            if (i == 3) {
                bytes.write(0xE9); // Latin-1 e-acute: not UTF-8
                bytes.write("?;c1;c2;c3;c4;B".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            bytes.write(10);
        }
        Files.write(table, bytes.toByteArray());
        return table;
    }

    @Test
    void tableRewriteRefusesAfterMalformedInput() throws Exception {
        Path table = PluginData.getQuestionDataTable().toPath();
        Files.copy(FIXTURES.resolve("questionTable.dat"), table, StandardCopyOption.REPLACE_EXISTING);
        PlayerMock manager = player("Mgr1");
        QuizGame game = quizGame(manager);
        game.loadQuestionsFromDataFile(table.toFile(), new ArrayList<>(List.of(2)));
        game.getQuestions().get(0).setQuestion("Edited?");
        // the table gets a bad byte after the question was loaded (a Scanner reads nothing at all from such a file)
        tableWithALatin1Byte();
        byte[] before = Files.readAllBytes(table);

        org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class,
                () -> game.saveQuestionsToDataFile(table.toFile()));

        org.junit.jupiter.api.Assertions.assertArrayEquals(before, Files.readAllBytes(table));
    }

    @Test
    void tableLoadWarnsWhenReadingStoppedOnMalformedInput() throws Exception {
        Path table = tableWithALatin1Byte();
        PlayerMock manager = player("Mgr1");
        QuizGame game = quizGame(manager);

        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            game.loadQuestionsFromDataFile(table.toFile(), new ArrayList<>(List.of(1, 2, 3, 4, 5)));
            assertEquals(List.of("Question table questionTable.dat holds bytes that are not UTF-8; reading stopped "
                    + "early, later questions were not loaded."), warnings(log));
        }
    }

    private static String doc(int... numbers) {
        StringBuilder sb = new StringBuilder("{\"questions\":[");
        for (int i = 0; i < numbers.length; i++) {
            sb.append(i == 0 ? "" : ",").append("{\"Question\":\"Q").append(numbers[i])
                    .append("?\",\"Type\":\"Free\",\"Categories\":\"abc\",\"Answer\":\"A\"}");
        }
        return sb.append("],\"description\":\"Submitted quiz questions.\"}").toString();
    }

    /** What the last {@link #submitted} load logged at WARNING or above; each test that causes one asserts it. */
    private List<String> loadWarnings = List.of();

    private int submitted(String content) throws Exception {
        Files.writeString(PluginData.getSubmittedQuestionsFile().toPath(), content);
        plugin.submissions().clearQuestions();
        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            PluginData.loadSubmittedQuestions(plugin.submissions());
            loadWarnings = warnings(log);
        }
        return plugin.submissions().countQuestions();
    }

    @Test
    void theSubmitQuizBelongsToTheEnabledPluginSoAReloadLoadsOneCopy() throws Exception {
        Files.writeString(PluginData.getSubmittedQuestionsFile().toPath(), doc(1, 2));
        server.getPluginManager().disablePlugin(plugin);
        server.getPluginManager().enablePlugin(plugin);
        QuizGame first = plugin.submissions();
        assertEquals(2, first.countQuestions());

        server.getPluginManager().disablePlugin(plugin);
        server.getPluginManager().enablePlugin(plugin);

        QuizGame second = plugin.submissions();
        assertEquals(2, second.countQuestions(), "a reload must not add the file's questions a second time");
        org.junit.jupiter.api.Assertions.assertNotSame(first, second, "R21: made in onEnable, not at class load");
    }

    @Test
    void stackedSubmissionsLoadTheUnion() throws Exception {
        // {q1}{q1,q2} across a restart, then a new document {q3}: nothing may be lost
        assertEquals(3, submitted(doc(1) + doc(1, 2) + doc(3)));
        assertEquals(List.of("Submission file submitted.json holds 3 complete JSON documents. Loading the questions "
                + "of all of them."), loadWarnings);
        assertTrue(PluginData.getSubmittedQuestionsFile().exists(), "a complete stack stays in place");
        plugin.submissions().clearQuestions();
    }

    @Test
    void unreadableSubmissionsFileIsRenamedAsideNotOverwritten() throws Exception {
        String bad = "{\"questions\":[{\"Question\":\"Q?\",\"Type\":\"Nonsense\",\"Answer\":\"A\"}]}";
        assertEquals(0, submitted(bad));
        assertEquals(1, loadWarnings.size(), loadWarnings.toString());
        assertTrue(loadWarnings.get(0).startsWith("submitted.json could not be loaded: java.lang.NullPointerException"),
                loadWarnings.get(0));
        assertTrue(loadWarnings.get(0).contains(". Moved to submitted.json.unreadable-"), loadWarnings.get(0));
        Path dir = PluginData.getQuestionDir().toPath();
        assertTrue(!Files.exists(PluginData.getSubmittedQuestionsFile().toPath()));
        List<Path> aside;
        try (Stream<Path> files = Files.list(dir)) {
            aside = files.filter(p -> p.getFileName().toString().startsWith("submitted.json.unreadable-")).toList();
        }
        assertEquals(1, aside.size());
        assertEquals(bad, Files.readString(aside.get(0)));

        // a new submission now writes a fresh file and leaves the one set aside alone
        plugin.submissions().addQuestion(free(7), -1);
        plugin.submissions().saveQuestionsToJson(PluginData.getSubmittedQuestionsFile(), "d");
        assertEquals(bad, Files.readString(aside.get(0)));
        plugin.submissions().clearQuestions();
    }

    @Test
    void cutOffLastDocumentLoadsTheCompleteOnesAndSetsTheFileAside() throws Exception {
        String content = doc(1, 2) + doc(3, 4).substring(0, 60);
        assertEquals(2, submitted(content));
        assertEquals(2, loadWarnings.size(), loadWarnings.toString());
        assertEquals("Submission file submitted.json holds 1 complete JSON documents and a cut-off one. Loading the "
                + "questions of all of them.", loadWarnings.get(0));
        assertTrue(loadWarnings.get(1).startsWith("submitted.json ends in a cut-off document (the complete ones were "
                + "loaded). Moved to submitted.json.unreadable-"), loadWarnings.get(1));
        Path dir = PluginData.getQuestionDir().toPath();
        assertTrue(!Files.exists(PluginData.getSubmittedQuestionsFile().toPath()));
        try (Stream<Path> files = Files.list(dir)) {
            List<Path> aside = files.filter(p -> p.getFileName().toString().startsWith("submitted.json.unreadable-")).toList();
            assertEquals(1, aside.size());
            assertEquals(content, Files.readString(aside.get(0)));
        }
        plugin.submissions().clearQuestions();
    }

    /**
     * R35 (c): when an unreadable submitted.json can't even be moved aside (here the move is made to fail; on a
     * server, a folder the plugin may not change), it stays as it is for the rest of the run, as HighscoreStore keeps
     * an unreadable high score file: one SEVERE, and no submission rewrites it. The submitter is told nothing was
     * saved. A temporary probe showed the same on the 9718478 code with a real failed move (Windows keeps an open file
     * from being renamed): the next submission overwrote the file.
     */
    @Test
    void anUnreadableSubmissionsFileThatCannotBeMovedIsNeverOverwritten() throws Exception {
        Path file = PluginData.getSubmittedQuestionsFile().toPath();
        String bad = "{\"questions\":[{\"Question\":\"Q?\",\"Type\":\"Nonsense\",\"Answer\":\"A\"}]}";
        Files.writeString(file, bad);
        plugin.data().setMoveAsideForTests((from, to) -> {
            throw new java.io.IOException("the folder is read-only");
        });
        List<String> severe;
        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            plugin.submissions().clearQuestions();
            PluginData.loadSubmittedQuestions(plugin.submissions());
            severe = log.at(Level.SEVERE).stream().map(r -> r.getMessage()).toList();
        }
        assertEquals(1, severe.size(), severe.toString());
        assertTrue(severe.get(0).startsWith("submitted.json could not be loaded"), severe.get(0));
        assertTrue(severe.get(0).endsWith("It will not be changed while the server runs, so new submissions are "
                + "refused. Fix or move the file and restart."), severe.get(0));
        FakeDialogPort dialogs = new FakeDialogPort();
        plugin.setDialogPortForTests(dialogs);
        PlayerMock user = user("U1");
        run(user, "game submitquestion free");

        dialogs.respond(user, new DialogResponse("save", Map.of("question", "New?", "answer", "A",
                "categories", "a"), false));

        assertEquals("There was an error. Nothing was saved.", ((DialogView.Form) dialogs.last(user)).error());
        assertEquals(bad, Files.readString(file), "the unreadable file is never overwritten");
        assertEquals(0, plugin.submissions().countQuestions());
    }

    /** R35 (c): the next load that finds a readable file lifts it again. */
    @Test
    void aReadableSubmissionsFileAtTheNextLoadIsWritableAgain() throws Exception {
        plugin.data().setMoveAsideForTests((from, to) -> {
            throw new java.io.IOException("the folder is read-only");
        });
        submitted("{\"questions\":[{\"Type\":\"Nonsense\"}]}");
        assertEquals(1, loadWarnings.size(), "the SEVERE: " + loadWarnings);
        assertTrue(PluginData.submissionsReadOnly());

        assertEquals(2, submitted(doc(1, 2)));
        assertEquals(List.of(), loadWarnings);

        assertFalse(PluginData.submissionsReadOnly());
        plugin.submissions().clearQuestions();
    }

    @Test
    void badBytesInASubmissionsFileSetItAside() throws Exception {
        Files.write(PluginData.getSubmittedQuestionsFile().toPath(), new byte[] {'{', (byte) 0xE9, '}'});
        plugin.submissions().clearQuestions();
        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            PluginData.loadSubmittedQuestions(plugin.submissions());
            List<String> warnings = warnings(log);
            assertEquals(1, warnings.size(), warnings.toString());
            assertTrue(warnings.get(0).startsWith("submitted.json could not be loaded: "
                    + "java.nio.charset.MalformedInputException"), warnings.get(0));
        }
        assertTrue(!Files.exists(PluginData.getSubmittedQuestionsFile().toPath()));
    }

    @Test
    void reviewFilesLoadTheUnionToo() throws Exception {
        Files.writeString(PluginData.getQuestionDir().toPath().resolve("r2026_10_29.json"), doc(1) + doc(1, 2));
        PlayerMock manager = player("Mgr1");
        QuizGame game = quizGame(manager);
        plainMessages(manager);

        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            run(manager, "game loadquiz r2026_10_29");
            assertEquals(List.of("Submission file r2026_10_29.json holds 2 complete JSON documents. Loading the "
                    + "questions of all of them."), warnings(log));
        }

        assertEquals(2, game.countQuestions());
    }
}
