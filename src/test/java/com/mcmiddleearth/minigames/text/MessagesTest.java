package com.mcmiddleearth.minigames.text;

import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

class MessagesTest extends MiniGamesTest {

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    @Test
    void infoHasPrefixAndInfoColour() {
        Component info = plugin.messages().info("Hello");

        assertEquals("[MiniGames] Hello", plain(info));
        assertEquals(NamedTextColor.AQUA, info.color());
    }

    @Test
    void errorHasErrorColour() {
        Component error = plugin.messages().error("Nope");

        assertEquals("[MiniGames] Nope", plain(error));
        assertEquals(NamedTextColor.RED, error.color());
    }

    @Test
    void stressedIsGreenAndKeepsStrangeCharactersLiteral() {
        Component stressed = plugin.messages().stressed("a§b<red>c");

        assertEquals("a§b<red>c", plain(stressed));
        assertEquals(NamedTextColor.GREEN, stressed.color());
    }

    @Test
    void sectionRoundTrip() {
        String legacy = "§aHi §bthere";

        assertEquals(legacy, LegacyText.toSection(LegacyText.fromSection(legacy)));
    }

    @Test
    void missingArgumentsTextUnchanged() {
        PlayerMock manager = player("M1");

        run(manager, "game kick");

        assertEquals("[MiniGames] You're missing arguments for this command.", plainMessages(manager).get(0));
    }

    @Test
    void clickableRunsCommand() {
        Component link = plugin.messages().clickable(Component.text("join"), "/game join g1");

        ClickEvent click = link.clickEvent();
        assertInstanceOf(ClickEvent.Action.class, click.action());
        assertEquals(ClickEvent.Action.RUN_COMMAND, click.action());
        assertEquals("/game join g1", ((ClickEvent.Payload.Text) click.payload()).value());
    }

    @Test
    void suggestableOnlyFillsTheChatBox() {
        Component link = plugin.messages().suggestable(Component.text("end"), "/game end");

        assertEquals(ClickEvent.Action.SUGGEST_COMMAND, link.clickEvent().action());
    }

    @Test
    void sendInfoPutsThePrefixBeforeTheBodyAndTheBodyKeepsItsOwnColour() {
        PlayerMock player = player("P1");

        plugin.messages().sendInfo(player, Component.text().append(plugin.messages().stressed("Bob"))
                .append(Component.text(" joined")).build());

        Component sent = player.nextComponentMessage();
        assertEquals("[MiniGames] Bob joined", plain(sent));
        assertEquals(NamedTextColor.AQUA, sent.color());
        assertEquals(NamedTextColor.GREEN, sent.children().get(1).children().get(0).color());
        assertNull(player.nextComponentMessage());
    }

    @Test
    void broadcastReachesEveryPlayerWithThePrefix() {
        PlayerMock a = player("A1");
        PlayerMock b = player("B1");

        plugin.messages().broadcast(Component.text("Hi all"));

        assertEquals("[MiniGames] Hi all", plainMessages(a).get(0));
        assertEquals("[MiniGames] Hi all", plainMessages(b).get(0));
    }

    @Test
    void indentedLineLinesUpUnderThePrefix() {
        assertEquals(" ".repeat(11) + "/game join", plain(plugin.messages().indentedInfoLine(Component.text("/game join"))));
    }

    @Test
    void sectionBridgeMatchesTheOldAnnouncementString() {
        Component built = Component.text().append(plugin.messages().stressed("Bob"))
                .append(Component.text(" started a new ", NamedTextColor.AQUA))
                .append(plugin.messages().stressed("RACE")).build();

        assertEquals("§aBob§b started a new §aRACE", LegacyText.toSection(built));
    }
}
