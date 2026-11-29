package com.mcmiddleearth.minigames.game;

import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.input.DialogPort;
import com.mcmiddleearth.minigames.input.DialogResponse;
import com.mcmiddleearth.minigames.input.DialogView;
import com.mcmiddleearth.minigames.input.FakeDialogPort;
import com.mcmiddleearth.minigames.quizQuestion.ChoiceQuestion;
import com.mcmiddleearth.minigames.quizQuestion.FreeQuestion;
import com.mcmiddleearth.minigames.quizQuestion.NumberQuestion;
import com.mcmiddleearth.minigames.quizQuestion.SingleChoiceQuestion;
import com.mcmiddleearth.minigames.scoreboard.QuizGameScoreboard;
import com.mcmiddleearth.minigames.testutil.LogCapture;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import com.mcmiddleearth.minigames.testutil.PaperChat;
import com.mcmiddleearth.minigames.testutil.TestClickCallbackProvider;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Quiz questions through dialogs (Task 13). The expected texts are 2.6.3's, as recorded in the survey
 * (input-and-data.md §1.2, §2.2) and checked on the 2.6.3 conversation code before the move. Tests named after an
 * approved change (spec §5.2, fix 1.10) failed on 2.6.3.
 */
class QuizGameTest extends MiniGamesTest {

    private static final String GANDALF = "Of what race is Gandalf?";

    private FakeDialogPort dialogs;
    private PlayerMock manager;
    private PlayerMock p1;
    private PlayerMock p2;
    private QuizGame game;
    /** Every chat line a player got, in order, with its click events; drained by {@link #lines}. */
    private final Map<PlayerMock, List<Component>> received = new HashMap<>();

    @BeforeEach
    void quiz() {
        dialogs = new FakeDialogPort();
        plugin.setDialogPortForTests(dialogs);
        manager = player("Mgr");
        run(manager, "game create quiz q1");
        game = (QuizGame) PluginData.getGame("q1");
        run(manager, "game ready");
        run(manager, "game leave");     // a manager who isn't playing
        p1 = player("P1");
        p2 = player("P2");
        run(p1, "game join q1");
        run(p2, "game join q1");
        lines(manager);
        lines(p1);
        lines(p2);
    }

    // ---------------------------------------------------------------- helpers

    private void send() {
        run(manager, "game send");
        server.getScheduler().performOneTick();
    }

    private static SingleChoiceQuestion gandalf() {
        return new SingleChoiceQuestion(GANDALF, new String[] {"Vala", "Maia", "Man", "Elf"}, "B", "a");
    }

    /**
     * The 2.6.3 shuffle picks a slot per choice from Math.random. This feeds it: P1 sees Maia, Vala, Man, Elf and P2
     * sees Elf, Man, Maia, Vala.
     */
    private void twoShuffles() {
        Deque<Double> draws = new ArrayDeque<>(List.of(0.3, 0.0, 0.5, 0.75, 0.8, 0.6, 0.3, 0.0));
        game.shuffleChoicesWith(draws::removeFirst);
    }

    /** Drains the player's chat and keeps the components, so a later click can find a button. */
    private List<String> lines(PlayerMock p) {
        List<String> out = new ArrayList<>();
        Component c;
        while ((c = p.nextComponentMessage()) != null) {
            received.computeIfAbsent(p, k -> new ArrayList<>()).add(c);
            out.add(plain(c));
        }
        return out;
    }

    private static String plain(Component c) {
        return PlainTextComponentSerializer.plainText().serialize(c);
    }

    private DialogView.Choice choice(Player p) {
        return assertInstanceOf(DialogView.Choice.class, dialogs.last(p));
    }

    private DialogView.Text text(Player p) {
        return assertInstanceOf(DialogView.Text.class, dialogs.last(p));
    }

    private static int indexOf(DialogView.Choice view, String choiceText) {
        for (int i = 0; i < view.labels().size(); i++) {
            if (view.labels().get(i).endsWith("] " + choiceText)) {
                return i;
            }
        }
        throw new AssertionError("no button for " + choiceText + " in " + view.labels());
    }

    private void click(PlayerMock p, int index) {
        dialogs.respond(p, new DialogResponse(String.valueOf(index), Map.of(), false));
    }

    private void submit(PlayerMock p, String typed) {
        dialogs.respond(p, new DialogResponse("submit", Map.of("answer", typed), false));
    }

    private void toggles(PlayerMock p, int... on) {
        Map<String, String> values = new HashMap<>();
        for (int i = 0; i < 4; i++) {
            values.put("option_" + i, "false");
        }
        for (int i : on) {
            values.put("option_" + i, "true");
        }
        dialogs.respond(p, new DialogResponse("submit", values, false));
    }

    private void escape(PlayerMock p) {
        dialogs.respond(p, DialogResponse.cancel());
    }

    /** Clicks the last [Answer] button the player got in chat. */
    private void clickAnswerButton(PlayerMock p) {
        lines(p);
        List<Component> all = received.getOrDefault(p, List.of());
        for (int i = all.size() - 1; i >= 0; i--) {
            ClickEvent<?> event = buttonIn(all.get(i), "[Answer]");
            if (event != null) {
                assertTrue(TestClickCallbackProvider.click(event, p));
                return;
            }
        }
        throw new AssertionError("no [Answer] button in " + all.stream().map(QuizGameTest::plain).toList());
    }

    private static ClickEvent<?> buttonIn(Component c, String label) {
        if (c.clickEvent() != null && plain(c).equals(label)) {
            return c.clickEvent();
        }
        for (Component child : c.children()) {
            ClickEvent<?> found = buttonIn(child, label);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    /** The colour of the first coloured part of the line. */
    private static TextColor colour(Component c) {
        if (c.color() != null) {
            return c.color();
        }
        for (Component child : c.children()) {
            TextColor found = colour(child);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private int score(Player p) {
        return ((QuizGameScoreboard) game.getBoard()).getScore(p.getName());
    }

    private int quizWins(Player p) {
        return plugin.highscores().getWins(p.getUniqueId()).get("Quiz wins");
    }

    private static final String NUMBER_TIMEOUT
            = "[MiniGames] Time to answer expired. Correct answer: 50.Allowed deviation from correct answer was 5.";

    // ---------------------------------------------------------------- choices

    @Test
    void singleChoiceShowsFourButtonsInPlayersOrder() {
        twoShuffles();
        game.addQuestion(gandalf(), -1);
        send();

        DialogView.Choice v1 = choice(p1);
        assertEquals("Lore Quiz", v1.title());
        assertEquals(GANDALF + "\n30 seconds to answer", v1.body());
        assertFalse(v1.multi());
        assertEquals(30, v1.seconds());
        assertEquals(List.of("[A] Maia", "[B] Vala", "[C] Man", "[D] Elf"), v1.labels());
        assertEquals(List.of("[A] Elf", "[B] Man", "[C] Maia", "[D] Vala"), choice(p2).labels());
        assertEquals(v1, game.viewFor(p1, game.getQuestions().get(0)), "viewFor gives the player's own order");
    }

    @Test
    void choicesKeepTheirOrderWhenRandomChoicesIsOff() {
        run(manager, "game random off");
        game.addQuestion(gandalf(), -1);
        send();
        assertEquals(List.of("[A] Vala", "[B] Maia", "[C] Man", "[D] Elf"), choice(p1).labels());
        assertEquals(List.of("[A] Vala", "[B] Maia", "[C] Man", "[D] Elf"), choice(p2).labels());
    }

    @Test
    void wrongAnswerNamesCorrectLetterInPlayersOrder() {
        twoShuffles();
        game.addQuestion(gandalf(), -1);
        send();
        lines(p1);
        lines(p2);

        click(p1, indexOf(choice(p1), "Vala"));
        click(p2, indexOf(choice(p2), "Elf"));

        assertEquals(List.of("[Your Answer] B",
                "[MiniGames] You failed to answer this Question correctly. Correct answer: A"), lines(p1));
        assertEquals(List.of("[Your Answer] A",
                "[MiniGames] You failed to answer this Question correctly. Correct answer: C"), lines(p2));
        assertEquals(0, score(p1));
    }

    @Test
    void correctAnswerScoresOne() {
        twoShuffles();
        game.addQuestion(gandalf(), -1);
        send();
        lines(p1);

        click(p1, indexOf(choice(p1), "Maia"));

        assertEquals(List.of("[Your Answer] A", "[MiniGames] You answered this Question correctly."), lines(p1));
        assertEquals(1, score(p1));
        assertEquals(0, score(p2));
    }

    @Test
    void multiChoiceMapsTogglesBackThroughTheShuffle() {
        twoShuffles();
        game.addQuestion(new ChoiceQuestion("Which are rings of power?", new String[] {"Narya", "Anduril", "Nenya", "Sting"},
                "AC", "a"), -1);
        send();
        DialogView.Choice v1 = choice(p1);
        assertTrue(v1.multi());
        assertEquals("Which are rings of power?\nMore than one answer may be correct.\n30 seconds to answer", v1.body());
        assertEquals(List.of("[A] Anduril", "[B] Narya", "[C] Nenya", "[D] Sting"), v1.labels());
        lines(p1);
        lines(p2);

        toggles(p1, indexOf(v1, "Narya"), indexOf(v1, "Nenya"));
        DialogView.Choice v2 = choice(p2);
        toggles(p2, indexOf(v2, "Narya"));

        assertEquals(List.of("[Your Answer] BC", "[MiniGames] You answered this Question correctly."), lines(p1));
        // 2.6.3 lists the correct letters in the order of the original letters (A, then C), each in the player's letters.
        assertEquals(List.of("[Your Answer] D",
                "[MiniGames] You failed to answer this Question correctly. Correct answer: DB"), lines(p2));
        assertEquals(1, score(p1));
    }

    @Test
    void multiWithNothingChosenReshows() {
        game.addQuestion(new ChoiceQuestion("Which are rings of power?", new String[] {"Narya", "Anduril", "Nenya", "Sting"},
                "AC", "a"), -1);
        send();
        DialogView.Choice first = choice(p1);
        lines(p1);

        toggles(p1);

        DialogView.Choice again = choice(p1);
        assertEquals("[Invalid input] You did not choose an answer.", again.error());
        assertEquals(first.labels(), again.labels());
        assertEquals(List.of(), lines(p1));
        assertTrue(game.getPlayersInQuestion().contains(p1));
    }

    // ---------------------------------------------------------------- numbers

    @Test
    void numberWithinPrecisionSaysAlmost() {
        game.addQuestion(new NumberQuestion("How old is Bilbo?", 50, 5, "a"), -1);
        send();
        DialogView.Text view = text(p1);
        assertEquals("How old is Bilbo?\n30 seconds to answer", view.body());
        assertEquals("Your answer (a whole number)", view.hint());
        assertEquals("", view.initial());
        assertNull(view.error());
        lines(p1);
        lines(p2);

        submit(p1, "53");
        submit(p2, "50");

        assertEquals(List.of("[Your Answer] 53",
                "[MiniGames] Almost! The right answer was 50 but you were close enough."), lines(p1));
        assertEquals(List.of("[Your Answer] 50", "[MiniGames] You answered this Question correctly."), lines(p2));
        assertEquals(1, score(p1));
        assertEquals(1, score(p2));
    }

    @Test
    void wrongNumberNamesAnswerAndDeviation() {
        game.addQuestion(new NumberQuestion("How old is Bilbo?", 50, 5, "a"), -1);
        send();
        lines(p1);

        submit(p1, "40");

        assertEquals(List.of("[Your Answer] 40", "[MiniGames] You failed to answer this Question correctly. "
                + "Correct answer was 50. Allowed deviation from correct answer was 5."), lines(p1));
    }

    @Test
    void numberParsesAsDecimal() {
        game.addQuestion(new NumberQuestion("Ten?", 10, 0, "a"), -1);
        send();
        lines(p1);

        submit(p1, "010");

        assertEquals(List.of("[Your Answer] 010", "[MiniGames] You answered this Question correctly."), lines(p1));
    }

    @Test
    void wrongFormatReshowsWithoutRestartingClock() {
        game.addQuestion(new NumberQuestion("How old is Bilbo?", 50, 5, "a"), -1);
        send();
        lines(p1);

        server.getScheduler().performTicks(20 * 20);
        submit(p1, " abc ");

        DialogView.Text again = text(p1);
        assertEquals("[Invalid input] You did not type in a whole number.", again.error());
        assertEquals(" abc ", again.initial(), "the dialog comes back with the player's value");
        assertEquals("How old is Bilbo?\n10 seconds to answer", again.body());
        assertEquals(10, again.seconds());
        assertEquals(List.of(), lines(p1), "a wrong format is no answer, so there is no echo");

        server.getScheduler().performTicks(9 * 20);
        assertEquals(List.of(), lines(p1), "still answering 29 s after the question");
        server.getScheduler().performTicks(20);
        assertEquals(List.of(NUMBER_TIMEOUT), lines(p1), "the limit stays 30 s from the question");
    }

    @Test
    void numberTimeoutKeepsTodaysMissingSpace() {
        game.addQuestion(new NumberQuestion("How old is Bilbo?", 50, 5, "a"), -1);
        send();
        lines(p1);
        server.getScheduler().performTicks(30 * 20);
        assertEquals(List.of(NUMBER_TIMEOUT), lines(p1));
    }

    @Test
    void sendWithAnswerTimeUsesItAsTheLimit() {
        game.addQuestion(new NumberQuestion("How old is Bilbo?", 50, 5, "a"), -1);
        run(manager, "game send 45");
        server.getScheduler().performOneTick();
        assertEquals("How old is Bilbo?\n45 seconds to answer", text(p1).body());
        lines(p1);
        server.getScheduler().performTicks(44 * 20);
        assertEquals(List.of(), lines(p1));
        server.getScheduler().performTicks(20);
        assertEquals(List.of(NUMBER_TIMEOUT), lines(p1));
    }

    // ---------------------------------------------------------------- free answers

    @Test
    void freeAnswerIsTrimmed() {
        game.addQuestion(new FreeQuestion("Where did the Rohirrim take refuge?", "Helm's Deep", "a"), -1);
        send();
        DialogView.Text view = text(p1);
        assertEquals("Your answer", view.hint());
        lines(p1);
        lines(p2);

        submit(p1, "  helm's   DEEP ");
        submit(p2, "Helms Deep");

        assertEquals(List.of("[Your Answer] helm's DEEP", "[MiniGames] You answered this Question correctly."), lines(p1));
        assertEquals(List.of("[Your Answer] Helms Deep",
                "[MiniGames] You failed to answer this Question correctly. Correct answer: Helm's Deep"), lines(p2));
    }

    @Test
    void freeAnswerFoldsAccentsAsBefore() {
        game.addQuestion(new FreeQuestion("Who was Eomund's daughter?", "Éowyn", "a"), -1);
        send();
        lines(p1);
        submit(p1, "eowyn");
        assertEquals(List.of("[Your Answer] eowyn", "[MiniGames] You answered this Question correctly."), lines(p1));
    }

    @Test
    void emptyFreeAnswerReshows() {
        game.addQuestion(new FreeQuestion("Thorin's sword?", "Orcrist", "a"), -1);
        send();
        lines(p1);

        submit(p1, "   ");

        DialogView.Text again = text(p1);
        assertEquals("[Invalid input] You did not type in an answer.", again.error());
        assertEquals(List.of(), lines(p1));
        assertTrue(game.getPlayersInQuestion().contains(p1));
    }

    // ---------------------------------------------------------------- time limit and [Answer]

    @Test
    void timeoutSendsTodaysTextAndClosesOurDialog() {
        twoShuffles();
        game.addQuestion(gandalf(), -1);
        send();
        lines(p1);
        lines(p2);
        Object otherDialog = new Object();
        plugin.dialogTracker().shown(p2.getUniqueId(), otherDialog);    // another MiniGames dialog replaced ours

        server.getScheduler().performTicks(30 * 20);

        assertEquals(List.of("[MiniGames] Time to answer expired. Correct answer: A"), lines(p1));
        assertEquals(List.of("[MiniGames] Time to answer expired. Correct answer: C"), lines(p2));
        assertEquals(List.of(p1.getUniqueId()), dialogs.closed(), "only the dialog that is still ours is closed");
        assertTrue(plugin.dialogTracker().isOurs(p2.getUniqueId(), otherDialog));
        assertFalse(game.isPlayerInQuestion());
    }

    @Test
    void answerButtonReopensWhileTimeRemains() {
        twoShuffles();
        game.addQuestion(gandalf(), -1);
        send();
        assertEquals(List.of("[Question] " + GANDALF + " [Answer]"), lines(p1));
        DialogView.Choice first = choice(p1);

        escape(p1);
        assertEquals(List.of(), lines(p1), "Escape is no answer yet");
        assertTrue(game.getPlayersInQuestion().contains(p1));

        server.getScheduler().performTicks(10 * 20);
        clickAnswerButton(p1);
        assertEquals(2, dialogs.shown().stream().filter(s -> s.player().equals(p1.getUniqueId())).count());
        DialogView.Choice reopened = choice(p1);
        assertEquals(first.labels(), reopened.labels(), "the same order as before");
        assertEquals(GANDALF + "\n20 seconds to answer", reopened.body());

        click(p1, indexOf(reopened, "Maia"));
        assertEquals(List.of("[Your Answer] A", "[MiniGames] You answered this Question correctly."), lines(p1));

        clickAnswerButton(p1);
        assertEquals(2, dialogs.shown().stream().filter(s -> s.player().equals(p1.getUniqueId())).count(),
                "an answered question doesn't open again");

        server.getScheduler().performTicks(20 * 20);
        long shownToP2 = dialogs.shown().stream().filter(s -> s.player().equals(p2.getUniqueId())).count();
        clickAnswerButton(p2);
        assertEquals(shownToP2, dialogs.shown().stream().filter(s -> s.player().equals(p2.getUniqueId())).count(),
                "after the time limit [Answer] does nothing");
    }

    @Test
    void answerIsNotSentToOthers() {
        PlayerMock spectator = player("Spec");
        run(spectator, "game spectate q1");
        game.addQuestion(new FreeQuestion("Thorin's sword?", "Orcrist", "a"), -1);
        send();
        lines(p1);
        lines(p2);
        lines(manager);
        lines(spectator);
        while (server.getConsoleSender().nextComponentMessage() != null) { }
        List<String> logged = new ArrayList<>();
        Handler capture = new Handler() {
            @Override public void publish(LogRecord record) {
                logged.add(String.valueOf(record.getMessage()) + " " + record.getThrown());
            }
            @Override public void flush() { }
            @Override public void close() { }
        };
        List<Logger> loggers = List.of(Logger.getLogger(""), Bukkit.getLogger(), plugin.getLogger());
        loggers.forEach(l -> l.addHandler(capture));
        try {
            submit(p1, "Glamdring");
        } finally {
            loggers.forEach(l -> l.removeHandler(capture));
        }

        assertEquals(List.of("[Your Answer] Glamdring",
                "[MiniGames] You failed to answer this Question correctly. Correct answer: Orcrist"), lines(p1));
        assertEquals(List.of(), lines(p2));
        assertEquals(List.of(), lines(manager));
        assertEquals(List.of(), lines(spectator));
        assertNull(server.getConsoleSender().nextComponentMessage());
        assertTrue(logged.stream().noneMatch(l -> l.contains("Glamdring")), logged.toString());
    }

    @Test
    void publicChatDuringAnOpenQuestionIsBlockedWithANotice() {
        PaperChat.Relay relay = PaperChat.relay(server, MockBukkit.createMockPlugin("ChatRelay"));
        twoShuffles();
        game.addQuestion(gandalf(), -1);
        send();
        lines(p1);
        lines(p2);
        lines(manager);

        PaperChat.Result result = PaperChat.chat(server, p1, "Maia");

        assertTrue(result.legacyCancelled(), "cancelled before a legacy chat listener can pass it on");
        assertTrue(result.cancelled());
        assertEquals(List.of(), relay.legacy);
        assertEquals(List.of(), relay.modern);
        assertEquals(List.of("[MiniGames] Your message wasn't sent: use [Answer] to answer."), lines(p1));
        assertEquals(List.of(), lines(p2));
        assertEquals(List.of(), lines(manager));
        assertEquals(0, score(p1), "a chat line is never taken as the answer");
        assertTrue(game.getPlayersInQuestion().contains(p1));

        click(p1, indexOf(choice(p1), "Maia"));
        lines(p1);
        assertFalse(PaperChat.chat(server, p1, "easy one").cancelled(), "after answering, chat goes through");
        assertEquals(List.of("P1: easy one"), relay.modern);
        assertFalse(PaperChat.chat(server, manager, "nice").cancelled(), "a manager who isn't answering chats freely");
    }

    @Test
    void chatIsFreeAgainWhenTheQuestionTimesOut() {
        game.addQuestion(gandalf(), -1);
        send();
        assertTrue(PaperChat.chat(server, p2, "Maia").cancelled());

        server.getScheduler().performTicks(30 * 20);

        assertFalse(PaperChat.chat(server, p2, "Maia").cancelled());
    }

    @Test
    void chatIsFreeAgainWhenTheQuizEnds() {
        game.addQuestion(gandalf(), -1);
        send();

        run(manager, "game end");

        assertFalse(PaperChat.chat(server, p1, "gg").cancelled());
        assertFalse(PaperChat.chat(server, p2, "gg").cancelled());
    }

    // ---------------------------------------------------------------- who gets the question

    @Test
    void playerWithOurFormOpenGetsOnlyTheAnswerButton() {
        twoShuffles();
        game.addQuestion(gandalf(), -1);
        plugin.confirmations().ask(p1, "Sure?", () -> { });
        DialogView confirmation = dialogs.last(p1);

        send();

        assertSame(confirmation, dialogs.last(p1), "no question dialog on top of the form");
        assertEquals(List.of("[Question] " + GANDALF + " [Answer]"), lines(p1));
        assertTrue(game.getPlayersInQuestion().contains(p1));
        assertInstanceOf(DialogView.Choice.class, dialogs.last(p2));

        clickAnswerButton(p1);
        assertEquals(List.of("[A] Maia", "[B] Vala", "[C] Man", "[D] Elf"), choice(p1).labels());
    }

    @Test
    void playerWithAQuestionFormOpenGetsOnlyTheAnswerButton() {
        game.addQuestion(gandalf(), -1);
        run(p1, "game submitquestion free");
        DialogView form = assertInstanceOf(DialogView.Form.class, dialogs.last(p1));
        lines(p1);

        send();

        assertSame(form, dialogs.last(p1), "no question dialog on top of the question form");
        assertEquals(List.of("[Question] " + GANDALF + " [Answer]"), lines(p1));
        assertInstanceOf(DialogView.Choice.class, dialogs.last(p2));
    }

    @Test
    void spectatorsAndNonPlayingManagerGetNoDialog() {
        PlayerMock spectator = player("Spec");
        run(spectator, "game spectate q1");
        lines(spectator);
        lines(manager);
        game.addQuestion(gandalf(), -1);
        send();

        assertNull(dialogs.last(spectator));
        assertNull(dialogs.last(manager));
        assertEquals(List.of(), lines(spectator));
        assertFalse(game.getPlayersInQuestion().contains(manager));
        // The manager still gets the details, in the original order with the correct choice stressed.
        assertEquals(List.of("[Type] SINGLE choice question", "[Question] " + GANDALF,
                "[A] Vala", "[B] Maia", "[C] Man", "[D] Elf"), lines(manager));
        List<Component> details = received.get(manager);
        List<Component> last = details.subList(details.size() - 6, details.size());
        assertEquals(NamedTextColor.GOLD, colour(last.get(0)));
        assertEquals(NamedTextColor.GOLD, colour(last.get(2)));
        assertEquals(NamedTextColor.GREEN, colour(last.get(3)));
    }

    @Test
    void managerDetailsForFreeAndNumberQuestions() {
        game.addQuestion(new FreeQuestion("Thorin's sword?", "Orcrist", "a"), -1);
        send();
        assertEquals(List.of("[Type] FREE answer question", "[Question] Thorin's sword?", "[Answer] Orcrist"),
                lines(manager));
        server.getScheduler().performTicks(30 * 20);
        lines(manager);

        game.addQuestion(new NumberQuestion("How old is Bilbo?", 50, 5, "a"), -1);
        send();
        assertEquals(List.of("[Type] NUMBER answer question", "[Question] How old is Bilbo?", "[Answer] 50",
                "[Precision] 5"), lines(manager));
    }

    @Test
    void aPlayingManagerAnswersLikeEveryoneElse() {
        run(manager, "game join q1");
        game.addQuestion(gandalf(), -1);
        lines(manager);
        send();
        assertInstanceOf(DialogView.Choice.class, dialogs.last(manager));
        assertEquals(List.of("[Question] " + GANDALF + " [Answer]"), lines(manager));
    }

    @Test
    void scoreboardAndBossBarCountdownStayAsTheyWere() {
        String section = String.valueOf((char) 167);
        game.addQuestion(gandalf(), -1);
        game.addQuestion(gandalf(), -1);
        org.bukkit.scoreboard.Objective timer = game.getBoard().getScoreboard().getObjective("timer");
        send();

        assertEquals(section + "eQuiz: Question 1", game.getBossBar().getTitle());
        assertEquals(30, timer.getScore(section + "e time remaining: ").getScore());
        assertEquals(2, timer.getScore(section + "c players thinking: ").getScore());
        assertEquals(Component.text("Question 1 / 2"), timer.displayName());

        server.getScheduler().performTicks(20);
        assertEquals(29, timer.getScore(section + "e time remaining: ").getScore());
        click(p1, 0);
        assertEquals(1, timer.getScore(section + "c players thinking: ").getScore());
    }

    // ---------------------------------------------------------------- ending

    @Test
    void lastAnswerStopsTheQuestion() {
        game.addQuestion(gandalf(), -1);
        game.addQuestion(gandalf(), -1);
        send();
        click(p1, 0);
        assertTrue(game.isPlayerInQuestion());
        click(p2, 0);
        assertFalse(game.isPlayerInQuestion());
        lines(manager);
        send();
        assertFalse(lines(manager).contains("[MiniGames] Wait until all players finished the last question."));
        assertInstanceOf(DialogView.Choice.class, dialogs.last(p1));
    }

    @Test
    void anAnswerThroughThePublicMethodLeavesNoTrackerEntry() {
        game.addQuestion(gandalf(), -1);
        game.addQuestion(gandalf(), -1);
        send();
        assertTrue(plugin.dialogTracker().hasOurForm(p1.getUniqueId()));

        game.answer(p1, new DialogResponse("0", Map.of(), false));

        assertFalse(game.getPlayersInQuestion().contains(p1));
        assertFalse(plugin.dialogTracker().hasOurForm(p1.getUniqueId()),
                "P49: an entry left behind would keep the busy rule on for the next question");
        assertTrue(plugin.dialogTracker().hasOurForm(p2.getUniqueId()), "P2's question is still open");
    }

    @Test
    void leaveCancelsThatPlayersQuestion() {
        game.addQuestion(gandalf(), -1);
        game.addQuestion(gandalf(), -1);
        send();
        lines(p1);

        run(p1, "game leave");

        assertEquals(List.of("[MiniGames] Question cancelled.", "[MiniGames] You left the minigame q1."), lines(p1));
        assertTrue(dialogs.closed().contains(p1.getUniqueId()));
        assertFalse(game.getPlayersInQuestion().contains(p1));
        assertTrue(game.getPlayersInQuestion().contains(p2));
    }

    @Test
    void kickCancelsThatPlayersQuestion() {
        game.addQuestion(gandalf(), -1);
        game.addQuestion(gandalf(), -1);
        send();
        lines(p2);

        run(manager, "game kick P2");

        assertEquals(List.of("[MiniGames] Question cancelled.", "[MiniGames] You were kicked from the game by Mgr."),
                lines(p2));
        assertTrue(dialogs.closed().contains(p2.getUniqueId()));
        assertFalse(game.getPlayersInQuestion().contains(p2));
    }

    @Test
    void quitCancelsThatPlayersQuestion() {
        game.addQuestion(gandalf(), -1);
        game.addQuestion(gandalf(), -1);
        send();
        lines(p1);

        p1.disconnect();

        assertEquals(List.of("[MiniGames] Question cancelled."), lines(p1));
        assertFalse(game.getPlayersInQuestion().contains(p1));
        assertTrue(game.isPlayerInQuestion(), "P2 is still answering");
        click(p2, 0);
        assertFalse(game.isPlayerInQuestion());
    }

    @Test
    void gameEndCancelsAndAnnouncesOnceOnTheLastQuestion() {
        twoShuffles();
        game.addQuestion(gandalf(), -1);
        send();
        click(p1, indexOf(choice(p1), "Maia"));
        lines(p2);

        run(manager, "game end");

        assertEquals(List.of("[MiniGames] Question cancelled.", "[MiniGames] The game q1 ended."), lines(p2));
        assertTrue(dialogs.closed().contains(p2.getUniqueId()));
        assertEquals(1, quizWins(p1), "2.6.3 announces the winner when the game ends on the last question");
    }

    /**
     * R35 (n), R45's rule for Quiz: a server stop on the last question settles nothing. The question closes for the
     * players still answering, and no quiz winner is announced or recorded; only {@code /game end}, or the quiz
     * running out of questions, decides one.
     */
    @Test
    void serverStopOnTheLastQuestionRecordsNoWinner() {
        twoShuffles();
        game.addQuestion(gandalf(), -1);
        send();
        click(p1, indexOf(choice(p1), "Maia"));
        lines(p2);

        plugin.endAllGamesForShutdown();

        assertTrue(game.hasEnded());
        assertEquals(List.of("[MiniGames] Question cancelled.", "[MiniGames] The game q1 ended."), lines(p2));
        assertTrue(dialogs.closed().contains(p2.getUniqueId()));
        assertEquals(0, quizWins(p1), "no winner at a server stop");
    }

    /** R35 (n): the same when the game ends on its own because its manager stayed offline. */
    @Test
    void managerOfflineEndOnTheLastQuestionRecordsNoWinner() {
        twoShuffles();
        game.addQuestion(gandalf(), -1);
        run(manager, "game send 1000");        // open long enough for the manager check to end the game first
        server.getScheduler().performOneTick();
        click(p1, indexOf(choice(p1), "Maia"));
        manager.disconnect();

        server.getScheduler().performTicks(6000);   // the check runs every 3000 ticks and ends at the second miss

        assertTrue(game.hasEnded(), "the game ended on its own");
        assertEquals(0, quizWins(p1), "no winner when the manager went away");
    }

    @Test
    void clearOnLastQuestionAnnouncesOnce() {
        twoShuffles();
        game.addQuestion(gandalf(), -1);
        send();
        click(p1, indexOf(choice(p1), "Maia"));
        lines(p2);
        lines(manager);

        run(manager, "game clear");

        assertEquals(List.of("[MiniGames] Question cancelled."), lines(p2));
        assertEquals(List.of("[MiniGames] You removed all questions from this Lore Quiz."), lines(manager));
        assertEquals(1, quizWins(p1));
    }

    @Test
    void clearWithNoSingleWinnerTellsTheManagerOnce() {
        game.addQuestion(gandalf(), -1);
        send();
        lines(manager);

        run(manager, "game clear");

        assertEquals(List.of("[MiniGames] There is no single winner. You can add more questions or announce "
                        + "multiple winners with /game winner", "[MiniGames] You removed all questions from this Lore Quiz."),
                lines(manager));
    }

    @Test
    void serverStopMidQuestionRunsNoCallback() {
        game.addQuestion(gandalf(), -1);
        game.addQuestion(gandalf(), -1);
        send();

        server.getPluginManager().disablePlugin(plugin);
        lines(p1);
        click(p1, 0);
        clickAnswerButton(p1);

        assertEquals(List.of(), lines(p1));
        assertEquals(0, score(p1));
        assertEquals(1, dialogs.shown().stream().filter(s -> s.player().equals(p1.getUniqueId())).count());
    }

    @Test
    void answerFromAPlayerWhoLostThePermissionIsRefused() {
        PlayerMock user = user("U1");
        run(user, "game join q1");
        game.addQuestion(gandalf(), -1);
        send();
        lines(user);
        for (PermissionAttachmentInfo info : user.getEffectivePermissions()) {
            if (info.getAttachment() != null) {
                info.getAttachment().unsetPermission("minigames.user");
            }
        }
        assertFalse(user.hasPermission("minigames.user"));

        click(user, 0);

        assertEquals(List.of("[MiniGames] You don't have permission to run this command."), lines(user));
        assertTrue(game.getPlayersInQuestion().contains(user));
    }

    @Test
    void aQuestionThatCannotBeShownSaysSoAndStaysOpen() {
        game.addQuestion(gandalf(), -1);
        plugin.setDialogPortForTests(new DialogPort() {
            @Override public void show(Player p, DialogView view, Consumer<DialogResponse> onResponse) {
                throw new IllegalStateException("client can't show dialogs");
            }
            @Override public void close(Player p) { }
        });
        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            send();
            // the tracker's WARNING for each player, with the port's exception, out of the test output (P50)
            List<LogRecord> warnings = log.at(java.util.logging.Level.WARNING);
            assertEquals(List.of("Could not show a dialog to P1.", "Could not show a dialog to P2."),
                    warnings.stream().map(LogRecord::getMessage).toList());
            for (LogRecord warning : warnings) {
                assertEquals("client can't show dialogs", warning.getThrown().getMessage());
            }
        }

        List<String> got = lines(p1);
        assertEquals(List.of("[Question] " + GANDALF + " [Answer]",
                "[MiniGames] The question couldn't be shown. Click [Answer] in chat to try again."), got);
        assertTrue(game.getPlayersInQuestion().contains(p1));
        assertFalse(plugin.dialogTracker().hasOurForm(p1.getUniqueId()));

        plugin.setDialogPortForTests(dialogs);
        clickAnswerButton(p1);
        assertNotNull(dialogs.last(p1));
    }
}
