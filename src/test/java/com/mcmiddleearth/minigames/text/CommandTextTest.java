package com.mcmiddleearth.minigames.text;

import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.game.QuizGame;
import com.mcmiddleearth.minigames.quizQuestion.SingleChoiceQuestion;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The text and click actions of the converted shared and command layer, as 2.6.3 showed them. */
class CommandTextTest extends MiniGamesTest {

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    private static List<Component> drain(PlayerMock player) {
        List<Component> out = new ArrayList<>();
        Component next;
        while ((next = player.nextComponentMessage()) != null) {
            out.add(next);
        }
        return out;
    }

    /** The first click event in the component or its children. */
    private static ClickEvent firstClick(Component component) {
        if (component.clickEvent() != null) {
            return component.clickEvent();
        }
        for (Component child : component.children()) {
            ClickEvent click = firstClick(child);
            if (click != null) {
                return click;
            }
        }
        return null;
    }

    private static String commandOf(ClickEvent click) {
        return ((ClickEvent.Payload.Text) click.payload()).value();
    }

    private AbstractGame createGame(PlayerMock manager) {
        run(manager, "game create hide r1");
        AbstractGame game = plugin.games().byName("r1").orElseThrow();
        game.announceGame();
        return game;
    }

    @Test
    void announcementIsOneClickableLineToEveryone() {
        PlayerMock manager = player("Mgr1");
        PlayerMock other = player("Other1");
        AbstractGame game = createGame(manager);
        drain(other);

        game.announceGame();   // announcing again repeats the broadcast

        List<Component> sent = drain(other);
        assertEquals("[MiniGames] Mgr1 started a new Hide and Seek game. To play that game, click here or type in chat: /game join r1",
                plain(sent.get(0)));
        assertEquals(ClickEvent.Action.SUGGEST_COMMAND, firstClick(sent.get(0)).action());
        assertEquals("/game join r1", commandOf(firstClick(sent.get(0))));
    }

    @Test
    void checkListsAnnouncedGamesWithPlayerCount() {
        PlayerMock manager = player("Mgr1");
        PlayerMock other = player("Other1");
        createGame(manager);
        run(player("Third1"), "game join r1");
        drain(other);

        run(other, "game check");

        List<Component> sent = drain(other);
        List<String> lines = new ArrayList<>();
        sent.forEach(c -> lines.add(plain(c)));
        assertEquals(ClickEvent.Action.SUGGEST_COMMAND, firstClick(sent.get(1)).action());
        assertEquals("/game join r1", commandOf(firstClick(sent.get(1))));
        assertEquals(List.of("[MiniGames] Running minigames (click to join):",
                "r1: Hide and Seek with Mgr1 (2 players)"), lines);
    }

    @Test
    void infoReadsAsBefore() {
        PlayerMock manager = player("Mgr1");
        createGame(manager);
        drain(manager);

        run(manager, "game info");

        assertEquals(List.of("[MiniGames] You are in a Hide and Seek game.", "Game manager is Mgr1.",
                "Players in the game are:", "Mgr1"), plainMessages(manager));
    }

    @Test
    void infoListsPlayersSeparatedByCommas() {
        PlayerMock manager = player("Mgr1");
        PlayerMock second = player("Second1");
        createGame(manager);
        run(second, "game join r1");
        drain(manager);

        run(manager, "game info r1");

        List<String> lines = plainMessages(manager);
        assertEquals("[MiniGames] r1 is a Hide and Seek game.", lines.get(0));
        assertEquals("Players in the game are:", lines.get(2));
        assertTrue(lines.get(3).matches("Mgr1, Second1|Second1, Mgr1"), lines.get(3));
    }

    @Test
    void leaveAsManagerOffersTheEndCommandWithoutRunningIt() {
        PlayerMock manager = player("Mgr1");
        createGame(manager);
        run(manager, "game leave");
        drain(manager);

        run(manager, "game leave");

        List<Component> sent = drain(manager);
        assertEquals("[MiniGames] You are not part of a game. You can end a game you manage with: /game end",
                plain(sent.get(0)));
        ClickEvent click = firstClick(sent.get(0));
        assertEquals(ClickEvent.Action.SUGGEST_COMMAND, click.action());
        assertEquals("/game end", commandOf(click));
        assertEquals(NamedTextColor.RED, sent.get(0).color());
    }

    @Test
    void helpListPagesAndOffersTheNextPage() {
        PlayerMock manager = player("Mgr1");

        run(manager, "game help");

        List<Component> sent = drain(manager);
        assertEquals("[MiniGames] Help for ALL commands.", plain(sent.get(0)));
        assertEquals(10, sent.subList(1, 11).stream().filter(c -> plain(c).startsWith("/game ")).count());
        Component pager = sent.get(11);
        assertTrue(plain(pager).matches("Page 1/\\d+ \\[Next ›\\]"), plain(pager));
        assertEquals("/game help  2", commandOf(firstClick(pager)));
        assertEquals("http://www.mcmiddleearth.com/resources/minigames-manual.94", plain(sent.get(12)));
    }

    @Test
    void helpForOneCommandShowsTheUsage() {
        PlayerMock manager = player("Mgr1");

        run(manager, "game help join");

        List<String> lines = plainMessages(manager);
        assertEquals("[MiniGames] Help for minigames command:", lines.get(0));
        assertEquals("/game join <gamename>: The player issuing this command joins the game with name <gamename>.",
                lines.get(1));
    }

    @Test
    void helpForUnknownCommandIsIndentedUnderThePrefix() {
        PlayerMock manager = player("Mgr1");

        run(manager, "game help nosuch");

        assertEquals(" ".repeat(11) + "/game nosuch: There is no such command.", plainMessages(manager).get(0));
    }

    @Test
    void filesListShowsNameDescriptionAndSubFolders() throws IOException {
        PlayerMock manager = player("Mgr1");
        File questionDir = PluginData.getQuestionDir();
        Files.createDirectories(questionDir.toPath().resolve("old"));
        Files.writeString(questionDir.toPath().resolve("mine.json"), "{\"description\":\"my questions\"}");

        run(manager, "game files quiz");

        List<Component> sent = drain(manager);
        assertEquals("[MiniGames] Saved quiz files. ", plain(sent.get(0)));
        assertEquals("<old>", plain(sent.get(1)));
        assertEquals(ClickEvent.Action.RUN_COMMAND, firstClick(sent.get(1)).action());
        assertEquals("/game files quiz old", commandOf(firstClick(sent.get(1))));
        // the name and the description run together, as in 2.6.3
        assertEquals("minemy questions", plain(sent.get(2)));
        assertEquals(ClickEvent.Action.SUGGEST_COMMAND, firstClick(sent.get(2)).action());
        assertEquals("/game loadquiz mine", commandOf(firstClick(sent.get(2))));
    }

    @Test
    void gameChatKeepsTheTagAndWhiteText() {
        PlayerMock manager = player("Mgr1");
        PlayerMock second = player("Second1");
        createGame(manager);
        run(second, "game join r1");
        drain(manager);
        drain(second);

        run(manager, "gc hello there");

        Component line = drain(second).get(0);
        assertEquals("<Manager Mgr1> hello there ", plain(line));
        assertEquals(NamedTextColor.WHITE, line.children().get(1).color());
    }

    @Test
    void joiningTellsTheOthersWithAPrefixedInfoLine() {
        PlayerMock manager = player("Mgr1");
        PlayerMock second = player("Second1");
        createGame(manager);
        drain(manager);

        run(second, "game join r1");

        assertEquals(List.of("[MiniGames] Second1 joined the game."), plainMessages(manager));
        assertTrue(plainMessages(second).contains(
                "[MiniGames] You joined the minigame r1. For conversations please use the game chat with /gc <message>"));
    }

    @Test
    void aSectionSignInChatStaysLiteral() {
        PlayerMock manager = player("Mgr1");
        PlayerMock second = player("Second1");
        createGame(manager);
        run(second, "game join r1");
        drain(second);

        run(manager, "gc a§cb");

        assertEquals("<Manager Mgr1> a§cb ", plainMessages(second).get(0));
    }
    /** The hover event of the component or of its first child that has one. */
    private static HoverEvent<?> firstHover(Component component) {
        if (component.hoverEvent() != null) {
            return component.hoverEvent();
        }
        for (Component child : component.children()) {
            HoverEvent<?> hover = firstHover(child);
            if (hover != null) {
                return hover;
            }
        }
        return null;
    }

    /** The colour the client draws the first text holding {@code needle} in, inherited colours included. */
    private static TextColor colourOf(Component component, String needle, TextColor inherited) {
        TextColor here = component.color() != null ? component.color() : inherited;
        if (component instanceof TextComponent text && text.content().contains(needle)) {
            return here;
        }
        for (Component child : component.children()) {
            TextColor found = colourOf(child, needle, here);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    /**
     * The question list's hover keeps 2.6.3's details: the type and the question in gold and yellow, the correct
     * choice in green and the others in gold, one line each. Task 21 builds it from the questions' components; the
     * hover is compared as the client draws it, so a {@code §} code and a component colour count the same.
     */
    @Test
    void questionListHoverShowsTheDetailsInTheirColours() {
        PlayerMock manager = player("Mgr1");
        run(manager, "game create quiz q1");
        QuizGame quiz = (QuizGame) plugin.games().byName("q1").orElseThrow();
        quiz.addQuestion(new SingleChoiceQuestion("Of what race is Gandalf?", new String[] {"Vala", "Maia", "Man", "Elf"},
                "B", "a"), -1);
        drain(manager);

        run(manager, "game question list");

        Component line = drain(manager).stream().filter(c -> plain(c).contains("Of what race")).findFirst()
                .orElseThrow();
        Component drawn = LegacyText.fromSection(LegacyText.toSection((Component) firstHover(line).value()));
        assertEquals(String.join("\n", "[Type] SINGLE choice question ", "[Question] Of what race is Gandalf? ",
                "[A] Vala ", "[B] Maia ", "[C] Man ", "[D] Elf ", ""), plain(drawn));
        assertEquals(NamedTextColor.GOLD, colourOf(drawn, "[Type]", null));
        assertEquals(NamedTextColor.YELLOW, colourOf(drawn, "SINGLE choice question", null));
        assertEquals(NamedTextColor.GOLD, colourOf(drawn, "[Question]", null));
        assertEquals(NamedTextColor.YELLOW, colourOf(drawn, "Of what race", null));
        assertEquals(NamedTextColor.GOLD, colourOf(drawn, "[A] Vala", null));
        assertEquals(NamedTextColor.GREEN, colourOf(drawn, "[B] Maia", null));
        assertEquals(NamedTextColor.GOLD, colourOf(drawn, "[D] Elf", null));
    }
}
