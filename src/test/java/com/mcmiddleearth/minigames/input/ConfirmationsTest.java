package com.mcmiddleearth.minigames.input;

import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.testutil.LogCapture;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfirmationsTest extends MiniGamesTest {

    private FakeDialogPort dialogs;

    @BeforeEach
    void fakeDialogs() {
        dialogs = new FakeDialogPort();
        plugin.setDialogPortForTests(dialogs);
    }

    private Path quizFile(String name) throws IOException {
        Path file = PluginData.getQuestionDir().toPath().resolve(name + ".json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{\"questions\":[]}");
        return file;
    }

    @Test
    void confirmDeleteActsOnItsOwnFile() throws IOException {
        Path a = quizFile("alpha");
        Path b = quizFile("beta");
        PlayerMock staff1 = player("Staff1");
        PlayerMock staff2 = player("Staff2");
        run(staff1, "game delete quiz alpha");
        run(staff2, "game delete quiz beta");
        assertInstanceOf(DialogView.Confirm.class, dialogs.last(staff1));

        dialogs.yes(staff1);
        assertFalse(Files.exists(a));
        assertTrue(Files.exists(b));

        dialogs.yes(staff2);
        assertFalse(Files.exists(b));
    }

    @Test
    void confirmDeleteAsksAndAnswersInTheWordsOf263() throws IOException {
        Path a = quizFile("alpha");
        PlayerMock staff = player("Staff1");
        plainMessages(staff);
        run(staff, "game delete quiz alpha");
        DialogView.Confirm view = (DialogView.Confirm) dialogs.last(staff);
        assertEquals("Are you sure to delete alpha.json? There is no undo.", view.body());

        dialogs.yes(staff);
        assertFalse(Files.exists(a));
        assertEquals(List.of("[MiniGames] File deleted."), plainMessages(staff));
    }

    @Test
    void noKeepsTheFileAndSaysSo() throws IOException {
        Path a = quizFile("alpha");
        PlayerMock staff = player("Staff1");
        run(staff, "game delete quiz alpha");
        plainMessages(staff);

        dialogs.no(staff);
        assertTrue(Files.exists(a));
        assertEquals(List.of("[MiniGames] You cancelled deletion."), plainMessages(staff));
    }

    @Test
    void aSecondClickDoesNothing() {
        PlayerMock p = player("Staff1");
        AtomicInteger yes = new AtomicInteger();
        plugin.confirmations().ask(p, "Sure?", yes::incrementAndGet);

        dialogs.yes(p);
        dialogs.yes(p);
        dialogs.no(p);
        assertEquals(1, yes.get());
    }

    @Test
    void confirmationExpiresAfter60s() {
        PlayerMock p = player("Staff1");
        AtomicLong nanos = new AtomicLong();
        Confirmations confirmations = new Confirmations(plugin, nanos::get);
        AtomicInteger yes = new AtomicInteger();
        AtomicInteger no = new AtomicInteger();
        confirmations.ask(p, "Sure?", new String[0], yes::incrementAndGet, no::incrementAndGet);

        nanos.set(TimeUnit.SECONDS.toNanos(60) + 1);
        dialogs.yes(p);

        assertEquals(0, yes.get());
        assertEquals(1, no.get(), "an expired confirmation counts as the abandon of 2.6.3");
    }

    @Test
    void confirmationStillWorksJustBeforeTheLimit() {
        PlayerMock p = player("Staff1");
        AtomicLong nanos = new AtomicLong();
        Confirmations confirmations = new Confirmations(plugin, nanos::get);
        AtomicInteger yes = new AtomicInteger();
        confirmations.ask(p, "Sure?", new String[0], yes::incrementAndGet, () -> { });

        nanos.set(TimeUnit.SECONDS.toNanos(59));
        dialogs.yes(p);
        assertEquals(1, yes.get());
    }

    @Test
    void aConfirmationThatCannotBeShownRunsNo() throws IOException {
        Path a = quizFile("alpha");
        PlayerMock staff = player("Staff1");
        plugin.setDialogPortForTests(throwingPort());
        plainMessages(staff);

        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            run(staff, "game delete quiz alpha");
            assertShowFailureLogged(log, "Staff1");
        }

        assertTrue(Files.exists(a));
        assertEquals(List.of("[MiniGames] " + DialogTracker.SHOW_FAILED, "[MiniGames] You cancelled deletion."),
                plainMessages(staff), "the no path of 2.6.3, after the error line");

        AtomicInteger yes = new AtomicInteger();
        AtomicInteger no = new AtomicInteger();
        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            plugin.confirmations().ask(staff, "Sure?", yes::incrementAndGet, no::incrementAndGet);
            server.getScheduler().performTicks(60 * 20 + 1);
            assertShowFailureLogged(log, "Staff1");
        }
        assertEquals(0, yes.get());
        assertEquals(1, no.get(), "once: the timeout doesn't run it a second time");
    }

    private static DialogPort throwingPort() {
        return new DialogPort() {
            @Override
            public void show(org.bukkit.entity.Player who, DialogView view,
                             java.util.function.Consumer<DialogResponse> onResponse) {
                throw new IllegalStateException("no dialogs here");
            }

            @Override
            public void close(org.bukkit.entity.Player who) {
            }
        };
    }

    /**
     * The tracker's one WARNING for a dialog that could not be shown (R30 c), with the port's exception, taken out of
     * the test output (P50). The capture used to stay on the plugin's logger, which every later test class shares by
     * name, and silenced their output.
     */
    private static void assertShowFailureLogged(LogCapture log, String player) {
        List<java.util.logging.LogRecord> warnings = log.at(java.util.logging.Level.WARNING);
        assertEquals(1, warnings.size(), warnings.toString());
        assertEquals("Could not show a dialog to " + player + ".", warnings.get(0).getMessage());
        assertInstanceOf(IllegalStateException.class, warnings.get(0).getThrown());
        assertEquals("no dialogs here", warnings.get(0).getThrown().getMessage());
    }

    @Test
    void timeoutClosesOurDialogAndCancels() {
        PlayerMock p = player("Staff1");
        AtomicInteger no = new AtomicInteger();
        plugin.confirmations().ask(p, "Sure?", () -> { }, no::incrementAndGet);

        server.getScheduler().performTicks(60 * 20 + 1);

        assertEquals(1, no.get());
        assertTrue(dialogs.closed().contains(p.getUniqueId()));
        assertFalse(plugin.dialogTracker().hasOurForm(p.getUniqueId()));
    }

    @Test
    void callbackAfterDisableDoesNothing() {
        PlayerMock p = player("Staff1");
        AtomicInteger yes = new AtomicInteger();
        AtomicInteger no = new AtomicInteger();
        plugin.confirmations().ask(p, "Sure?", yes::incrementAndGet, no::incrementAndGet);

        server.getPluginManager().disablePlugin(plugin);
        dialogs.yes(p);
        dialogs.no(p);

        assertEquals(0, yes.get());
        assertEquals(0, no.get());
    }

    @Test
    void callbackRechecksPermission() {
        PlayerMock p = player("Staff1");
        AtomicInteger yes = new AtomicInteger();
        plugin.confirmations().ask(p, "Sure?", new String[] {"minigames.staff"}, yes::incrementAndGet, () -> { });

        p.setOp(false);
        plainMessages(p);
        dialogs.yes(p);

        assertEquals(0, yes.get());
        assertEquals(List.of("[MiniGames] You don't have permission to run this command."), plainMessages(p));
    }

    @Test
    void aLeftPlayerCannotConfirm() {
        PlayerMock p = player("Staff1");
        AtomicInteger yes = new AtomicInteger();
        plugin.confirmations().ask(p, "Sure?", yes::incrementAndGet);

        p.disconnect();
        dialogs.yes(p);
        assertEquals(0, yes.get());
    }

    @Test
    void aNewQuestionReplacesTheOldOne() {
        PlayerMock p = player("Staff1");
        AtomicInteger first = new AtomicInteger();
        AtomicInteger second = new AtomicInteger();
        plugin.confirmations().ask(p, "First?", first::incrementAndGet);
        plugin.confirmations().ask(p, "Second?", second::incrementAndGet);

        dialogs.yes(p);
        assertEquals(0, first.get());
        assertEquals(1, second.get());
    }

    @Test
    void trackerOnlyClosesItsOwnDialog() {
        PlayerMock p = player("Staff1");
        Object ours = new Object();
        Object other = new Object();
        plugin.dialogTracker().shown(p.getUniqueId(), ours);
        assertTrue(plugin.dialogTracker().isOurs(p.getUniqueId(), ours));
        assertTrue(plugin.dialogTracker().hasOurForm(p.getUniqueId()));

        plugin.dialogTracker().closeIfOurs(p, other);
        assertTrue(dialogs.closed().isEmpty());

        plugin.dialogTracker().closeIfOurs(p, ours);
        assertEquals(List.of(p.getUniqueId()), dialogs.closed());
        assertFalse(plugin.dialogTracker().hasOurForm(p.getUniqueId()));
    }

    @Test
    void trackerForgetsAPlayerWhoLeaves() {
        PlayerMock p = player("Staff1");
        plugin.dialogTracker().shown(p.getUniqueId(), new Object());
        p.disconnect();
        assertFalse(plugin.dialogTracker().hasOurForm(p.getUniqueId()));
    }

    @Test
    void saveQuizOverExistingFileAsksAndKeepsItsOwnTarget() throws IOException {
        Path existing = quizFile("taken");
        PlayerMock manager = player("Mgr1");
        run(manager, "game create quiz q1");
        plainMessages(manager);

        run(manager, "game savequiz taken some description");
        DialogView.Confirm view = (DialogView.Confirm) dialogs.last(manager);
        assertEquals("A question file with that name already exists. Overwrite it?", view.body());
        assertEquals("{\"questions\":[]}", Files.readString(existing));

        dialogs.no(manager);
        assertEquals(List.of("[MiniGames] Saving questions cancelled."), plainMessages(manager));
        assertEquals("{\"questions\":[]}", Files.readString(existing));

        run(manager, "game savequiz taken some description");
        dialogs.yes(manager);
        assertEquals(List.of("[MiniGames] Questions of the game were saved to disk."), plainMessages(manager));
        assertTrue(Files.readString(existing).contains("some description"));
    }

    @Test
    void chatButtonRunsItsCallbackForThePlayerWhoClicks() {
        PlayerMock p = player("Staff1");
        AtomicInteger clicks = new AtomicInteger();
        net.kyori.adventure.text.Component button = ChatButtons.button(plugin, "Go", java.time.Duration.ofSeconds(30), who -> {
            assertEquals(p, who);
            clicks.incrementAndGet();
        });
        assertEquals("[Go]", net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(button));

        assertTrue(com.mcmiddleearth.minigames.testutil.TestClickCallbackProvider.click(button.clickEvent(), p));
        assertEquals(1, clicks.get());
    }

    @Test
    void chatButtonDoesNothingAfterDisable() {
        PlayerMock p = player("Staff1");
        AtomicInteger clicks = new AtomicInteger();
        net.kyori.adventure.text.Component button = ChatButtons.button(plugin, "Go", java.time.Duration.ofSeconds(30),
                who -> clicks.incrementAndGet());

        server.getPluginManager().disablePlugin(plugin);
        com.mcmiddleearth.minigames.testutil.TestClickCallbackProvider.click(button.clickEvent(), p);

        assertEquals(0, clicks.get(), "Paper keeps chat callbacks after a disable, so the button checks (R30)");
    }

    @Test
    void trackerShowFailureClearsTheEntryAndTellsThePlayer() {
        PlayerMock p = player("Staff1");
        plugin.setDialogPortForTests(new DialogPort() {
            @Override
            public void show(org.bukkit.entity.Player who, DialogView view,
                             java.util.function.Consumer<DialogResponse> onResponse) {
                throw new IllegalStateException("no dialogs here");
            }

            @Override
            public void close(org.bukkit.entity.Player who) {
            }
        });
        plainMessages(p);
        AtomicInteger answered = new AtomicInteger();

        boolean shown;
        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            shown = plugin.dialogTracker().show(p, new Object(), new DialogView.Confirm("Confirm", "Sure?"),
                    response -> answered.incrementAndGet());
            assertShowFailureLogged(log, "Staff1");
        }

        assertFalse(shown);
        assertFalse(plugin.dialogTracker().hasOurForm(p.getUniqueId()), "the entry is cleared (R30)");
        assertEquals(List.of("[MiniGames] " + DialogTracker.SHOW_FAILED), plainMessages(p));
        assertEquals(0, answered.get());
    }
}
