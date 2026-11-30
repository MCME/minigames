package com.mcmiddleearth.minigames.quizQuestion;

import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.game.QuizGame;
import com.mcmiddleearth.minigames.input.DialogResponse;
import com.mcmiddleearth.minigames.input.DialogView;
import com.mcmiddleearth.minigames.input.FakeDialogPort;
import com.mcmiddleearth.minigames.testutil.LegacyReaders;
import com.mcmiddleearth.minigames.testutil.LogCapture;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Create, submit and edit a quiz question through one form each (spec §5.2, Task 14). The field rules and the texts are
 * 2.6.3's (input-and-data.md §1.4, §1.5), checked on the 2.6.3 prompts with a probe before they were deleted. Tests
 * named after a form behaviour (Cancel, pre-fill, the error line, the 600 s lifetime) are new with the dialogs.
 */
class QuestionFormsTest extends MiniGamesTest {

    private static final String ADDED = "[MiniGames] You added a new question to the quiz.";
    private static final String SUBMITTED = "[MiniGames] You submitted a new question.";
    private static final String SAVED = "[MiniGames] Changes saved.";
    private static final String BAD_SINGLE = "[Invalid input] You did not type in a single answer letter.";
    private static final String BAD_MULTI = "[Invalid input] You did not type in possible answer letters.";
    private static final String BAD_NUMBER = "[Invalid input] You did not type in a whole number.";
    private static final String BAD_PRECISION = "Invalid input. Enter a whole number.";
    private static final String BAD_CATEGORIES
            = "[Invalid input] Type in the letters of the question categories, for example: 'abet'";

    private FakeDialogPort dialogs;
    private PlayerMock manager;
    private QuizGame game;

    @BeforeEach
    void quiz() {
        dialogs = new FakeDialogPort();
        plugin.setDialogPortForTests(dialogs);
        manager = player("Mgr");
        run(manager, "game create quiz q1");
        game = (QuizGame) PluginData.getGame("q1");
        plainMessages(manager);
    }

    // ---------------------------------------------------------------- helpers

    private DialogView.Form form(Player p) {
        return assertInstanceOf(DialogView.Form.class, dialogs.last(p));
    }

    private static List<String> keys(DialogView.Form form) {
        return form.fields().stream().map(DialogView.FormField::key).toList();
    }

    private static Map<String, String> initials(DialogView.Form form) {
        Map<String, String> values = new LinkedHashMap<>();
        for (DialogView.FormField field : form.fields()) {
            values.put(field.key(), field.initial());
        }
        return values;
    }

    private void save(PlayerMock p, Map<String, String> values) {
        dialogs.respond(p, response(values));
    }

    private static DialogResponse response(Map<String, String> values) {
        return new DialogResponse("save", values, false);
    }

    private static Map<String, String> choiceValues(String question, String a, String b, String c, String d,
                                                    String correct, String categories) {
        Map<String, String> values = new HashMap<>();
        values.put("question", question);
        values.put("choice_a", a);
        values.put("choice_b", b);
        values.put("choice_c", c);
        values.put("choice_d", d);
        values.put("correct", correct);
        values.put("categories", categories);
        return values;
    }

    private static Map<String, String> gandalf(String correct) {
        return choiceValues("Of what race is Gandalf?", "Vala", "Maia", "Man", "Elf", correct, "abc");
    }

    private static Map<String, String> freeValues(String question, String answer, String categories) {
        Map<String, String> values = new HashMap<>();
        values.put("question", question);
        values.put("answer", answer);
        values.put("categories", categories);
        return values;
    }

    private static Map<String, String> numberValues(String question, String answer, String precision,
                                                    String categories) {
        Map<String, String> values = freeValues(question, answer, categories);
        values.put("precision", precision);
        return values;
    }

    private QuestionForms forms() {
        return plugin.questionForms();
    }

    private String errorOf(QuestionType type, Map<String, String> values) {
        QuestionForms.ParsedQuestion parsed = forms().parse(type, response(values));
        assertNull(parsed.question(), "no question with an error");
        return parsed.error();
    }

    private AbstractQuestion parsed(QuestionType type, Map<String, String> values) {
        QuestionForms.ParsedQuestion parsed = forms().parse(type, response(values));
        assertNull(parsed.error(), () -> "unexpected error: " + parsed.error());
        return parsed.question();
    }

    private void takePermission(PlayerMock p, String node) {
        for (PermissionAttachmentInfo info : p.getEffectivePermissions()) {
            if (info.getAttachment() != null) {
                info.getAttachment().unsetPermission(node);
            }
        }
        assertFalse(p.hasPermission(node));
    }

    private static String doc(int... numbers) {
        StringBuilder sb = new StringBuilder("{\"questions\":[");
        for (int i = 0; i < numbers.length; i++) {
            sb.append(i == 0 ? "" : ",").append("{\"Question\":\"Q").append(numbers[i])
                    .append("?\",\"Type\":\"Free\",\"Categories\":\"abc\",\"Answer\":\"A\"}");
        }
        return sb.append("],\"description\":\"Submitted quiz questions.\"}").toString();
    }

    // ---------------------------------------------------------------- the brief's six

    @Test
    void createSingleChoiceAddsToQuiz() {
        run(manager, "game question single");
        DialogView.Form form = form(manager);
        assertEquals(List.of("question", "choice_a", "choice_b", "choice_c", "choice_d", "correct", "categories"),
                keys(form));
        assertNull(form.error());

        save(manager, gandalf("b"));

        assertEquals(1, game.countQuestions());
        AbstractQuestion q = game.getQuestions().get(0);
        SingleChoiceQuestion single = assertInstanceOf(SingleChoiceQuestion.class, q);
        assertEquals(QuestionType.SINGLE, single.getType());
        assertEquals("Of what race is Gandalf?", single.getQuestion());
        assertArrayEquals(new String[] {"Vala", "Maia", "Man", "Elf"}, single.getAnswers());
        assertEquals("B", single.getCorrectAnswer());
        assertEquals("abc", single.getCategories());
        assertEquals(0, single.getId(), "a new question has no table line yet");
        assertEquals(List.of(ADDED), plainMessages(manager));
        assertFalse(plugin.dialogTracker().hasOurForm(manager.getUniqueId()));
    }

    @Test
    void submitWritesSubmittedJsonAsOneDocument() throws Exception {
        // a stacked file from 2.6.3's append writer: its union is the submit quiz at enable (R27)
        Path file = PluginData.getSubmittedQuestionsFile().toPath();
        Files.writeString(file, doc(1) + doc(1, 2));
        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            server.getPluginManager().disablePlugin(plugin);
            server.getPluginManager().enablePlugin(plugin);
            // R27's one WARN for a stacked submissions file, taken out of the test output (R35 d)
            assertEquals(List.of("Submission file submitted.json holds 2 complete JSON documents. Loading the "
                    + "questions of all of them."), log.messagesAtLeast(java.util.logging.Level.WARNING).stream()
                    .filter(m -> m.startsWith("Submission file")).toList());
        }
        plugin.setDialogPortForTests(dialogs);
        assertEquals(2, plugin.submissions().countQuestions());
        PlayerMock user = user("U1");

        run(user, "game submitquestion free");
        save(user, freeValues("What is the elvish name of Thorins sword?", "Orcrist", "abcfgkt"));
        run(user, "game question submit number");
        save(user, numberValues("How old is Bilbo when he starts his journey to Erebor?", "50", "5", "abchjt"));

        assertEquals(List.of(SUBMITTED, SUBMITTED), plainMessages(user));
        JSONObject document = LegacyReaders.wholeFileDocument(file);     // 2.6.3's reader: exactly one document
        assertEquals("Submitted quiz questions.", document.get("description"));
        JSONArray questions = (JSONArray) document.get("questions");
        assertEquals(4, questions.size());
        JSONObject free = (JSONObject) questions.get(2);
        assertEquals("Free", free.get("Type"));
        assertEquals("Orcrist", free.get("Answer"));
        assertEquals("abcfgkt", free.get("Categories"));
        JSONObject number = (JSONObject) questions.get(3);
        assertEquals("number", number.get("Type"));
        assertEquals(50L, number.get("Answer"));
        assertEquals(5L, number.get("Precision"));
        assertEquals(4, plugin.submissions().countQuestions());
        assertTrue(game.getQuestions().isEmpty(), "a submission never lands in the manager's quiz");
    }

    @Test
    void editPrefillsAndKeepsUnchangedFields() {
        // stored values a new form would refuse: spaces, upper-case categories, a SINGLE with two letters (table line 108)
        SingleChoiceQuestion stored = new SingleChoiceQuestion("Of  what race is Gandalf? ",
                new String[] {"Vala", "Maia", "Man", "Elf"}, "BD", "ABC");
        stored.setId(42);
        game.addQuestion(stored, -1);

        run(manager, "game question edit 1");
        DialogView.Form form = form(manager);
        Map<String, String> shown = initials(form);
        assertEquals("Of  what race is Gandalf? ", shown.get("question"));
        assertEquals("Vala", shown.get("choice_a"));
        assertEquals("Elf", shown.get("choice_d"));
        assertEquals("BD", shown.get("correct"));
        assertEquals("ABC", shown.get("categories"));

        Map<String, String> typed = new HashMap<>(shown);
        typed.put("choice_c", "  Ent  ");
        save(manager, typed);

        assertEquals(List.of(SAVED), plainMessages(manager));
        assertEquals(1, game.countQuestions());
        AbstractQuestion q = game.getQuestions().get(0);
        assertSame(stored, q, "the question is changed in place, as 2.6.3 did");
        assertEquals("Of  what race is Gandalf? ", q.getQuestion(), "kept exactly, as '!keep' kept it");
        assertArrayEquals(new String[] {"Vala", "Maia", "Ent", "Elf"}, stored.getAnswers());
        assertEquals("BD", stored.getCorrectAnswer());
        assertEquals("ABC", stored.getCategories());
        assertEquals(42, stored.getId(), "its table line stays");
    }

    @Test
    void invalidCategoryReshowsFormWithValues() {
        run(manager, "game question single");
        Map<String, String> typed = gandalf("b");
        typed.put("categories", "aZ");

        save(manager, typed);

        DialogView.Form again = form(manager);
        assertEquals(BAD_CATEGORIES, again.error());
        assertEquals(typed, new HashMap<>(initials(again)), "the values entered come back");
        assertEquals(0, game.countQuestions());
        assertTrue(plainMessages(manager).isEmpty(), "the error is on the form, not in chat");
        assertTrue(plugin.dialogTracker().hasOurForm(manager.getUniqueId()));

        typed.put("categories", "az");
        save(manager, typed);
        assertEquals(1, game.countQuestions());
        assertEquals("az", game.getQuestions().get(0).getCategories());
        assertEquals(List.of(ADDED), plainMessages(manager));
    }

    @Test
    void valuesMayContainCancelAndKeep() {
        run(manager, "game question free");
        save(manager, freeValues("!cancel", "!keep", "a"));
        FreeQuestion created = assertInstanceOf(FreeQuestion.class, game.getQuestions().get(0));
        assertEquals("!cancel", created.getQuestion());
        assertEquals("!keep", created.getAnswer());
        assertEquals(List.of(ADDED), plainMessages(manager));

        run(manager, "game question edit 1");
        Map<String, String> typed = initials(form(manager));
        typed.put("question", "!keep");
        typed.put("answer", "!cancel");
        save(manager, typed);
        assertEquals("!keep", created.getQuestion(), "typed '!keep' is stored, not the old text");
        assertEquals("!cancel", created.getAnswer());
        assertEquals(List.of(SAVED), plainMessages(manager));
    }

    @Test
    void formExpiresAfter600s() {
        run(manager, "game question single");
        assertEquals(600, form(manager).seconds());

        server.getScheduler().performTicks(600 * 20 - 1);
        assertTrue(plugin.dialogTracker().hasOurForm(manager.getUniqueId()), "still open just before the limit");
        server.getScheduler().performTicks(2);
        assertFalse(plugin.dialogTracker().hasOurForm(manager.getUniqueId()),
                "R30(d): cleared at expiry, even if the client dropped the dialog");

        save(manager, gandalf("b"));
        assertEquals(0, game.countQuestions());
        assertEquals(List.of("[MiniGames] This form has expired. Nothing was saved."), plainMessages(manager));
    }

    // ---------------------------------------------------------------- the forms per type

    @Test
    void eachTypeHasTodaysFieldsInTodaysOrder() {
        assertEquals(List.of("question", "answer", "categories"), keys(forms().formFor(QuestionType.FREE, null)));
        assertEquals(List.of("question", "answer", "precision", "categories"),
                keys(forms().formFor(QuestionType.NUMBER, null)));
        assertEquals(List.of("question", "choice_a", "choice_b", "choice_c", "choice_d", "correct", "categories"),
                keys(forms().formFor(QuestionType.MULTI, null)));
        for (QuestionType type : QuestionType.values()) {
            DialogView.Form form = forms().formFor(type, null);
            for (DialogView.FormField field : form.fields()) {
                assertEquals(256, field.maxLength(), field.key());
                assertEquals("", field.initial(), field.key());
            }
        }
    }

    @Test
    void theFormListsTheCategoriesAs263Did() {
        DialogView.Form form = forms().formFor(QuestionType.FREE, null);
        assertTrue(form.body().contains("Categories for quiz questions:"), form.body());
        assertTrue(form.body().contains("a: All Lore (as mentioned in the books)"), form.body());
        assertTrue(form.body().contains("z: MCME"), form.body());
        assertTrue(form.body().contains("Type in the letters of the categories this question will be in."));
        assertTrue(forms().formFor(QuestionType.SINGLE, null).body().startsWith("Only one answer is correct."));
        assertTrue(forms().formFor(QuestionType.MULTI, null).body()
                .startsWith("More than one answer may be correct."));
    }

    @Test
    void questionTypeDefaultsToSingleAndAnUnknownTypeIsRefusedAsToday() {
        run(manager, "game question");
        assertEquals(7, form(manager).fields().size());
        run(manager, "game question riddle");
        assertEquals(List.of("[MiniGames] You specified an invalid question type. Valid question types are: "
                + "/game question [free|number|mulit|single]"), plainMessages(manager));
        PlayerMock user = user("U1");
        run(user, "game submitquestion riddle");
        assertEquals(List.of("[MiniGames] You specified an invalid question type. Valid question types are: "
                + "/game question [free|number|mulit|single]"), plainMessages(user));
    }

    @Test
    void aPositionInsertsTheQuestionThere() {
        game.addQuestion(new FreeQuestion("First?", "a", "a"), -1);
        game.addQuestion(new FreeQuestion("Second?", "b", "a"), -1);
        run(manager, "game question free 2");
        save(manager, freeValues("Inserted?", "c", "a"));
        assertEquals(List.of("First?", "Inserted?", "Second?"),
                game.getQuestions().stream().map(AbstractQuestion::getQuestion).toList());

        run(manager, "game question free 9");
        save(manager, freeValues("Last?", "d", "a"));
        assertEquals("Last?", game.getQuestions().get(3).getQuestion(), "a position out of range appends, as today");
    }

    // ---------------------------------------------------------------- field rules (2.6.3's)

    @Test
    void singleTakesExactlyOneLetterAToD() {
        assertEquals("B", parsed(QuestionType.SINGLE, gandalf(" b ")).getCorrectAnswer());
        assertEquals("B", parsed(QuestionType.SINGLE, gandalf("B")).getCorrectAnswer());
        assertEquals(BAD_SINGLE, errorOf(QuestionType.SINGLE, gandalf("ab")));
        assertEquals(BAD_SINGLE, errorOf(QuestionType.SINGLE, gandalf("e")));
        assertEquals(BAD_SINGLE, errorOf(QuestionType.SINGLE, gandalf("")));
    }

    @Test
    void multiTakesOneOrMoreLettersAToD() {
        assertEquals("AC", parsed(QuestionType.MULTI, gandalf("a c")).getCorrectAnswer());
        assertEquals("AC", parsed(QuestionType.MULTI, gandalf("CA")).getCorrectAnswer());
        assertEquals("A", parsed(QuestionType.MULTI, gandalf("aa")).getCorrectAnswer(), "duplicates collapse");
        assertEquals(BAD_MULTI, errorOf(QuestionType.MULTI, gandalf("ae")));
        assertEquals(BAD_MULTI, errorOf(QuestionType.MULTI, gandalf("")), "chat never sent an empty line");
        assertEquals(QuestionType.MULTI, parsed(QuestionType.MULTI, gandalf("a")).getType());
    }

    @Test
    void numberAndToleranceAreWholeNumbers() {
        NumberQuestion q = assertInstanceOf(NumberQuestion.class,
                parsed(QuestionType.NUMBER, numberValues("How old?", " 50 ", "5", "a")));
        assertEquals(50, q.getAnswer());
        assertEquals(5, q.getPrecision());
        assertEquals(-1, assertInstanceOf(NumberQuestion.class,
                parsed(QuestionType.NUMBER, numberValues("How old?", "50", "-1", "a"))).getPrecision(),
                "a negative tolerance is accepted, as today");
        assertEquals(BAD_NUMBER, errorOf(QuestionType.NUMBER, numberValues("How old?", "1.5", "5", "a")));
        assertEquals(BAD_NUMBER, errorOf(QuestionType.NUMBER, numberValues("How old?", "fifty", "5", "a")));
        assertEquals(BAD_NUMBER, errorOf(QuestionType.NUMBER, numberValues("How old?", "", "5", "a")));
        assertEquals(BAD_PRECISION, errorOf(QuestionType.NUMBER, numberValues("How old?", "50", "five", "a")));
    }

    @Test
    void aLeadingZeroIsDecimalNowAs263sOctalQuirkCameFromTheApi() {
        NumberQuestion q = assertInstanceOf(NumberQuestion.class,
                parsed(QuestionType.NUMBER, numberValues("How old?", "010", "09", "a")));
        assertEquals(10, q.getAnswer(), "2.6.3 stored 8");
        assertEquals(9, q.getPrecision(), "2.6.3 stored 0");
    }

    @Test
    void categoriesAreLettersOfTheCategoryFileCaseSensitive() {
        assertEquals("abz", parsed(QuestionType.FREE, freeValues("Q?", "A", "abz")).getCategories());
        assertEquals("ab", parsed(QuestionType.FREE, freeValues("Q?", "A", "  ab ")).getCategories());
        assertEquals(BAD_CATEGORIES, errorOf(QuestionType.FREE, freeValues("Q?", "A", "A")));
        assertEquals(BAD_CATEGORIES, errorOf(QuestionType.FREE, freeValues("Q?", "A", "a b")));
        assertEquals(BAD_CATEGORIES, errorOf(QuestionType.FREE, freeValues("Q?", "A", "a!")));
        assertEquals(BAD_CATEGORIES, errorOf(QuestionType.FREE, freeValues("Q?", "A", "")),
                "chat never sent an empty line");
    }

    @Test
    void textIsTrimmedAndItsSpacesCollapsedAsTheChatClientDid() {
        FreeQuestion q = assertInstanceOf(FreeQuestion.class,
                parsed(QuestionType.FREE, freeValues("  What is   the elvish name\tof Thorins sword? ", " Or crist ", "a")));
        assertEquals("What is the elvish name of Thorins sword?", q.getQuestion());
        assertEquals("Or crist", q.getAnswer());
        ChoiceQuestion c = assertInstanceOf(ChoiceQuestion.class,
                parsed(QuestionType.SINGLE, choiceValues("Q?", " Vala ", "Maia  Maia", "Man", "Elf", "a", "a")));
        assertArrayEquals(new String[] {"Vala", "Maia Maia", "Man", "Elf"}, c.getAnswers());
    }

    @Test
    void anEmptyBoxIsRefusedBecauseChatNeverSentOne() {
        assertEquals("[Invalid input] You did not type in the question.",
                errorOf(QuestionType.FREE, freeValues("   ", "A", "a")));
        assertEquals("[Invalid input] You did not type in an answer.",
                errorOf(QuestionType.FREE, freeValues("Q?", " ", "a")));
        assertEquals("[Invalid input] You did not type in choice C.",
                errorOf(QuestionType.SINGLE, choiceValues("Q?", "Vala", "Maia", "", "Elf", "a", "a")));
    }

    private static final String SEMICOLON = "[Invalid input] A question can't contain a ';'.";

    @Test
    void semicolonInAnyFieldIsRefused() {
        // R34: questionTable.dat is ';'-separated with no escaping, so acceptquestions would split such a line.
        // 2.6.3 accepted the ';' and corrupted the table line later.
        for (String key : List.of("question", "answer", "categories")) {
            Map<String, String> typed = freeValues("Q?", "A", "a");
            typed.put(key, typed.get(key) + ";x");
            assertEquals(SEMICOLON, errorOf(QuestionType.FREE, typed), key);
        }
        for (String key : List.of("question", "answer", "precision", "categories")) {
            Map<String, String> typed = numberValues("How old?", "50", "5", "a");
            typed.put(key, typed.get(key) + ";");
            assertEquals(SEMICOLON, errorOf(QuestionType.NUMBER, typed), key);
        }
        for (QuestionType type : List.of(QuestionType.SINGLE, QuestionType.MULTI)) {
            for (String key : List.of("question", "choice_a", "choice_b", "choice_c", "choice_d", "correct",
                    "categories")) {
                Map<String, String> typed = gandalf("b");
                typed.put(key, ";" + typed.get(key));
                assertEquals(SEMICOLON, errorOf(type, typed), type + " " + key);
            }
        }
    }

    @Test
    void theSemicolonErrorComesInFieldOrderAndTheFormComesBack() {
        Map<String, String> typed = choiceValues("Q?", "Vala", "Maia;", "", "Elf", "b", "a");
        assertEquals(SEMICOLON, errorOf(QuestionType.SINGLE, typed), "choice B comes before the empty choice C");
        typed.put("choice_b", "Maia");
        typed.put("choice_c", "Man");
        typed.put("question", "Q;?");
        typed.put("categories", "A");
        assertEquals(SEMICOLON, errorOf(QuestionType.SINGLE, typed), "the question comes before the categories");

        run(manager, "game question free");
        Map<String, String> free = freeValues("Thráin; or Thrór?", "Thrór", "a");
        save(manager, free);
        DialogView.Form again = form(manager);
        assertEquals(SEMICOLON, again.error());
        assertEquals(free, new HashMap<>(initials(again)));
        assertEquals(0, game.countQuestions());

        PlayerMock user = user("U1");
        run(user, "game submitquestion free");
        save(user, freeValues("Q?", "A;B", "a"));
        assertEquals(SEMICOLON, form(user).error());
        assertEquals(0, plugin.submissions().countQuestions());
        assertFalse(Files.exists(PluginData.getSubmittedQuestionsFile().toPath()), "nothing is written");
    }

    @Test
    void untouchedStoredSemicolonIsKeptOnEdit() {
        // old data may hold a ';' (2.6.3 let it in): an edit that leaves that field alone keeps it as it is
        FreeQuestion stored = new FreeQuestion("Thráin; or Thrór?", "A;B", "a");
        game.addQuestion(stored, -1);
        run(manager, "game question edit 1");
        Map<String, String> typed = initials(form(manager));
        typed.put("categories", "ab");
        save(manager, typed);
        assertEquals(List.of(SAVED), plainMessages(manager));
        assertEquals("Thráin; or Thrór?", stored.getQuestion());
        assertEquals("A;B", stored.getAnswer());
        assertEquals("ab", stored.getCategories());

        run(manager, "game question edit 1");
        typed = initials(form(manager));
        typed.put("answer", "C;D");
        save(manager, typed);
        assertEquals(SEMICOLON, form(manager).error(), "a changed field is checked");
        assertEquals("A;B", stored.getAnswer());
        assertTrue(plainMessages(manager).isEmpty());
    }

    @Test
    void theFirstErrorInFieldOrderIsShown() {
        Map<String, String> typed = choiceValues("", "Vala", "", "Man", "Elf", "x", "A");
        assertEquals("[Invalid input] You did not type in the question.", errorOf(QuestionType.SINGLE, typed));
        typed.put("question", "Q?");
        assertEquals("[Invalid input] You did not type in choice B.", errorOf(QuestionType.SINGLE, typed));
        typed.put("choice_b", "Maia");
        assertEquals(BAD_SINGLE, errorOf(QuestionType.SINGLE, typed));
        typed.put("correct", "a");
        assertEquals(BAD_CATEGORIES, errorOf(QuestionType.SINGLE, typed));
    }

    @Test
    void aParsedQuestionHoldsExactlyOneOfQuestionAndError() {
        assertThrows(IllegalArgumentException.class, () -> new QuestionForms.ParsedQuestion(null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new QuestionForms.ParsedQuestion(new FreeQuestion("Q?", "A", "a"), "error"));
    }

    // ---------------------------------------------------------------- results and cancel

    @Test
    void cancelSaysTodaysTexts() {
        run(manager, "game question single");
        dialogs.respond(manager, DialogResponse.cancel());
        assertEquals(List.of("[MiniGames] You cancelled creating a new Question."), plainMessages(manager));

        game.addQuestion(new FreeQuestion("Q?", "A", "a"), -1);
        run(manager, "game question edit 1");
        dialogs.respond(manager, DialogResponse.cancel());
        assertEquals(List.of("[MiniGames] You cancelled editing."), plainMessages(manager));
        assertEquals("Q?", game.getQuestions().get(0).getQuestion());

        PlayerMock user = user("U1");
        run(user, "game submitquestion");
        dialogs.respond(user, DialogResponse.cancel());
        assertEquals(List.of("[MiniGames] You cancelled creating a new Question."), plainMessages(user));
        assertEquals(0, plugin.submissions().countQuestions());
        assertFalse(Files.exists(PluginData.getSubmittedQuestionsFile().toPath()));
    }

    @Test
    void editOpensTheFormOfTheQuestionsOwnType() {
        game.addQuestion(new NumberQuestion("How old?", 50, 5, "ab"), -1);
        run(manager, "game question edit 1");
        DialogView.Form form = form(manager);
        assertEquals(Map.of("question", "How old?", "answer", "50", "precision", "5", "categories", "ab"),
                new HashMap<>(initials(form)));

        Map<String, String> typed = initials(form);
        typed.put("precision", "x");
        save(manager, typed);
        assertEquals(BAD_PRECISION, form(manager).error());
        typed.put("precision", "3");
        save(manager, typed);
        assertEquals(3, ((NumberQuestion) game.getQuestions().get(0)).getPrecision());
        assertEquals(50, ((NumberQuestion) game.getQuestions().get(0)).getAnswer());
    }

    @Test
    void editKeepsAStoredTextLongerThanTheBox() {
        String longQuestion = "Q".repeat(300) + "?";
        FreeQuestion stored = new FreeQuestion(longQuestion, "A", "a");
        game.addQuestion(stored, -1);
        run(manager, "game question edit 1");
        Map<String, String> shown = initials(form(manager));
        assertEquals(256, shown.get("question").length(), "the box holds 256");

        Map<String, String> typed = new HashMap<>(shown);
        typed.put("answer", "B");
        save(manager, typed);

        assertEquals(longQuestion, stored.getQuestion(), "an untouched field isn't cut to the box");
        assertEquals("B", stored.getAnswer());
    }

    private static final String TOO_LONG = "[Invalid input] A field can't be longer than 256 characters.";

    /**
     * R35 (a): the client keeps a box to 256 characters, but a modified client can send more. A changed value is
     * capped on the server too, after the spaces are collapsed, in every field of every type.
     */
    @Test
    void aChangedValueLongerThan256IsRefused() {
        String tooLong = "x".repeat(257);
        for (String key : List.of("question", "answer", "categories")) {
            Map<String, String> typed = freeValues("Q?", "A", "a");
            typed.put(key, tooLong);
            assertEquals(TOO_LONG, errorOf(QuestionType.FREE, typed), key);
        }
        for (String key : List.of("answer", "precision")) {
            Map<String, String> typed = numberValues("How old?", "50", "5", "a");
            typed.put(key, "1".repeat(257));
            assertEquals(TOO_LONG, errorOf(QuestionType.NUMBER, typed), key);
        }
        for (String key : List.of("choice_a", "correct")) {
            Map<String, String> typed = gandalf("b");
            typed.put(key, tooLong);
            assertEquals(TOO_LONG, errorOf(QuestionType.MULTI, typed), key);
        }
    }

    /** R35 (a): the cap counts the value as it is saved, after trimming and collapsing the spaces. */
    @Test
    void theCapCountsTheNormalisedValue() {
        String exactly = "y".repeat(256);
        assertEquals(exactly, parsed(QuestionType.FREE, freeValues("   " + exactly + "   ", "A", "a")).getQuestion());
        String spaced = "a" + " ".repeat(10) + "b".repeat(254);   // 265 typed, 256 once the run of spaces is one
        assertEquals("a " + "b".repeat(254), parsed(QuestionType.FREE, freeValues(spaced, "A", "a")).getQuestion());
    }

    /** R35 (a): an edit that changes a field to more than 256 characters is refused and saves nothing. */
    @Test
    void anEditTooLongSavesNothing() {
        FreeQuestion stored = new FreeQuestion("Q?", "A", "a");
        game.addQuestion(stored, -1);
        run(manager, "game question edit 1");
        Map<String, String> typed = new HashMap<>(initials(form(manager)));
        typed.put("answer", "z".repeat(300));

        save(manager, typed);

        assertEquals(TOO_LONG, form(manager).error());
        assertEquals("A", stored.getAnswer());
    }

    @Test
    void editOfAQuestionRemovedMeanwhileSavesNothing() {
        FreeQuestion first = new FreeQuestion("First?", "a", "a");
        FreeQuestion second = new FreeQuestion("Second?", "b", "a");
        game.addQuestion(first, -1);
        game.addQuestion(second, -1);
        run(manager, "game question edit 1");
        Map<String, String> typed = initials(form(manager));
        typed.put("question", "Edited?");
        run(manager, "game question remove 1");
        plainMessages(manager);

        save(manager, typed);

        assertEquals("Second?", game.getQuestions().get(0).getQuestion(),
                "2.6.3 wrote the edit into whatever question had moved up to that number");
        assertEquals(List.of("[MiniGames] That question is no longer in the quiz. Nothing was saved."),
                plainMessages(manager));
    }

    @Test
    void aGameThatEndedBeforeSaveGetsNothing() {
        run(manager, "game question free");
        run(manager, "game end");
        plainMessages(manager);

        save(manager, freeValues("Q?", "A", "a"));

        assertEquals(0, game.countQuestions());
        assertEquals(List.of("[MiniGames] That game has ended. Nothing was saved."), plainMessages(manager));
    }

    @Test
    void saveRechecksThePermission() {
        run(manager, "game question free");
        manager.setOp(false);
        manager.addAttachment(plugin, "minigames.user", true);
        save(manager, freeValues("Q?", "A", "a"));
        assertEquals(0, game.countQuestions());
        assertEquals(List.of("[MiniGames] You don't have permission to run this command."), plainMessages(manager));

        PlayerMock user = user("U1");
        run(user, "game submitquestion free");
        takePermission(user, "minigames.user");
        save(user, freeValues("Q?", "A", "a"));
        assertEquals(List.of("[MiniGames] You don't have permission to run this command."), plainMessages(user));
        assertEquals(0, plugin.submissions().countQuestions());
    }

    @Test
    void saveAndAcceptRereadWhoManagesTheQuiz() throws Exception {
        PlayerMock other = player("Other");
        run(manager, "game question free");
        run(manager, "game manager Other");
        plainMessages(manager);

        save(manager, freeValues("Q?", "A", "a"));

        assertEquals(0, game.countQuestions());
        assertEquals(List.of("[MiniGames] You are not the manager of this game."), plainMessages(manager));

        Path table = PluginData.getQuestionDataTable().toPath();
        Files.writeString(table, "abc;1;Old?;A\n");
        game.addQuestion(new FreeQuestion("New?", "B", "a"), -1);
        run(other, "game acceptquestions");
        run(other, "game manager Mgr");
        plainMessages(other);
        dialogs.yes(other);
        assertEquals(List.of("[MiniGames] You are not the manager of this game."), plainMessages(other));
        assertEquals("abc;1;Old?;A\n", Files.readString(table), "nothing accepted after the handover");
    }

    @Test
    void aSaveAfterTheServerStopsDoesNothing() {
        run(manager, "game question free");
        server.getPluginManager().disablePlugin(plugin);
        save(manager, freeValues("Q?", "A", "a"));
        assertEquals(0, game.countQuestions());
    }

    @Test
    void aSecondCommandOpensAFreshFormInsteadOfRefusing() {
        run(manager, "game question free");
        DialogView first = dialogs.last(manager);
        run(manager, "game question number");
        assertNotSame(first, dialogs.last(manager));
        assertEquals(4, form(manager).fields().size());
        assertTrue(plainMessages(manager).isEmpty(), "no 'You are already in a Conversation.'");
    }

    // ---------------------------------------------------------------- the submit quiz and its review

    @Test
    void aSubmissionThatCannotBeWrittenStaysOutOfTheSubmitQuizAndTheFormComesBack() throws Exception {
        PlayerMock user = user("U1");
        run(user, "game submitquestion free");
        save(user, freeValues("First?", "A", "a"));
        plainMessages(user);
        // a non-empty folder where submitted.json should be: the whole-file write can't replace it
        Path file = PluginData.getSubmittedQuestionsFile().toPath();
        Files.delete(file);
        Files.createDirectories(file.resolve("blocker"));

        run(user, "game submitquestion free");
        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            save(user, freeValues("Second?", "B", "a"));
            // the SEVERE is asserted, and the capture closed: the plugin's logger is shared with every later test
            // class, and setting it silent here hid their output (R35 d)
            List<java.util.logging.LogRecord> severe = log.at(java.util.logging.Level.SEVERE);
            assertEquals(1, severe.size(), severe.toString());
            assertEquals("Could not save a submitted question.", severe.get(0).getMessage());
            assertInstanceOf(java.io.IOException.class, severe.get(0).getThrown());
        }

        DialogView.Form again = form(user);
        assertEquals("There was an error. Nothing was saved.", again.error());
        assertEquals("Second?", initials(again).get("question"));
        assertEquals(1, plugin.submissions().countQuestions(), "memory still matches what was written");
        assertTrue(plainMessages(user).isEmpty());
    }

    @Test
    void reviewSeesTheSubmissionsAndEmptiesTheSubmitQuiz() throws Exception {
        PlayerMock user = user("U1");
        run(user, "game submitquestion free");
        save(user, freeValues("Q?", "A", "a"));
        PlayerMock staff = player("Staff");
        run(staff, "game reviewquestions check");
        assertEquals(List.of("[MiniGames] There is ONE submitted questions to review."), plainMessages(staff));

        run(staff, "game reviewquestions");

        assertEquals(0, plugin.submissions().countQuestions());
        assertFalse(Files.exists(PluginData.getSubmittedQuestionsFile().toPath()));
        QuizGame review = (QuizGame) PluginData.getGame("review1");
        assertEquals(1, review.countQuestions());
        assertEquals("Q?", review.getQuestions().get(0).getQuestion());
    }
}
