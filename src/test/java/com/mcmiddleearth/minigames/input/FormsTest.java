package com.mcmiddleearth.minigames.input;

import com.mcmiddleearth.minigames.testutil.LogCapture;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.LogRecord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The form flow shared by the question forms (spec §5.2, R30(d)). */
class FormsTest extends MiniGamesTest {

    private FakeDialogPort dialogs;
    private PlayerMock p;
    private final List<String> saved = new ArrayList<>();
    private final AtomicInteger cancelled = new AtomicInteger();

    @BeforeEach
    void fakeDialogs() {
        dialogs = new FakeDialogPort();
        plugin.setDialogPortForTests(dialogs);
        p = player("P1");
    }

    private static DialogView.Form form() {
        return new DialogView.Form("Title", "Body", List.of(
                new DialogView.FormField("name", "Name", "", 256, DialogView.FormField.Kind.TEXT)), null, 600);
    }

    /** Saves a name; an empty one is refused with an error line. */
    private Forms.OnSave saveName() {
        return (who, r) -> {
            String name = r.values().getOrDefault("name", "");
            if (name.isEmpty()) {
                return "Type a name.";
            }
            saved.add(who.getName() + ":" + name);
            return null;
        };
    }

    private void show(Forms forms) {
        forms.show(p, form(), saveName(), who -> cancelled.incrementAndGet());
    }

    private void save(String name) {
        dialogs.respond(p, new DialogResponse("save", Map.of("name", name), false));
    }

    @Test
    void aRefusedSaveBringsTheFormBackWithTheValuesAndTheError() {
        show(plugin.forms());
        save("");
        DialogView.Form again = assertInstanceOf(DialogView.Form.class, dialogs.last(p));
        assertEquals("Type a name.", again.error());
        assertEquals("", again.fields().get(0).initial());
        assertTrue(plugin.dialogTracker().hasOurForm(p.getUniqueId()));

        save("Frodo");
        assertEquals(List.of("P1:Frodo"), saved);
        assertFalse(plugin.dialogTracker().hasOurForm(p.getUniqueId()));
    }

    @Test
    void cancelAndEscapeRunTheCancelPath() {
        show(plugin.forms());
        dialogs.respond(p, DialogResponse.cancel());
        assertEquals(1, cancelled.get());
        assertTrue(saved.isEmpty());
    }

    @Test
    void aSecondClickDoesNothing() {
        show(plugin.forms());
        save("Frodo");
        save("Sam");
        dialogs.respond(p, DialogResponse.cancel());
        assertEquals(List.of("P1:Frodo"), saved);
        assertEquals(0, cancelled.get());
    }

    @Test
    void theErrorShowingGetsAFreshLifetimeAs263sTimerRestartedOnInput() {
        show(plugin.forms());
        server.getScheduler().performTicks(500 * 20);
        save("");
        server.getScheduler().performTicks(200 * 20);
        assertTrue(plugin.dialogTracker().hasOurForm(p.getUniqueId()), "700 s after the first showing, 200 after the second");
        save("Frodo");
        assertEquals(List.of("P1:Frodo"), saved);
    }

    @Test
    void anExpiredFormSaysSoOnEveryButtonAndSavesNothing() {
        show(plugin.forms());
        server.getScheduler().performTicks(600 * 20 + 1);
        assertFalse(plugin.dialogTracker().hasOurForm(p.getUniqueId()));
        plainMessages(p);

        dialogs.respond(p, DialogResponse.cancel());

        assertEquals(List.of("[MiniGames] " + Forms.EXPIRED), plainMessages(p));
        assertEquals(0, cancelled.get());
        assertTrue(saved.isEmpty());
    }

    @Test
    void aClickAfter600RealSecondsIsExpiredEvenWhenTheServerLags() {
        AtomicLong nanos = new AtomicLong();
        show(new Forms(plugin, nanos::get));
        nanos.set(TimeUnit.SECONDS.toNanos(600) + 1);
        plainMessages(p);

        save("Frodo");

        assertTrue(saved.isEmpty());
        assertEquals(List.of("[MiniGames] " + Forms.EXPIRED), plainMessages(p));
    }

    @Test
    void anExpiredFormStopsMatteringOnceAnotherDialogIsShown() {
        show(plugin.forms());
        DialogView expired = dialogs.last(p);
        server.getScheduler().performTicks(600 * 20 + 1);
        AtomicInteger yes = new AtomicInteger();
        plugin.confirmations().ask(p, "Sure?", yes::incrementAndGet);
        plainMessages(p);

        dialogs.respondTo(expired, new DialogResponse("save", Map.of("name", "Frodo"), false));
        assertTrue(plainMessages(p).isEmpty(), "the client replaced it, so a stray click is dropped");
        assertTrue(plugin.dialogTracker().hasOurForm(p.getUniqueId()), "and the confirmation is still open");

        dialogs.yes(p);
        assertEquals(1, yes.get());
        assertTrue(saved.isEmpty());
    }

    @Test
    void aQuitForgetsTheForm() {
        show(plugin.forms());
        p.disconnect();
        save("Frodo");
        assertTrue(saved.isEmpty());
        assertFalse(plugin.dialogTracker().hasOurForm(p.getUniqueId()));
    }

    @Test
    void nothingRunsAfterTheServerStops() {
        show(plugin.forms());
        server.getPluginManager().disablePlugin(plugin);
        save("Frodo");
        dialogs.respond(p, DialogResponse.cancel());
        assertTrue(saved.isEmpty());
        assertEquals(0, cancelled.get());
    }

    @Test
    void aFormThatCannotBeShownSaysSoAndLeavesNoEntry() {
        plugin.setDialogPortForTests(new DialogPort() {
            @Override public void show(org.bukkit.entity.Player who, DialogView view,
                                       java.util.function.Consumer<DialogResponse> onResponse) {
                throw new IllegalStateException("no dialogs here");
            }
            @Override public void close(org.bukkit.entity.Player who) { }
        });
        plainMessages(p);

        List<LogRecord> warnings;
        // the capture is closed again: the plugin's logger is shared by name with every later test class
        try (LogCapture log = LogCapture.of(plugin.getLogger())) {
            show(plugin.forms());
            warnings = log.at(Level.WARNING);
        }

        assertEquals(List.of("[MiniGames] " + DialogTracker.SHOW_FAILED), plainMessages(p));
        assertFalse(plugin.dialogTracker().hasOurForm(p.getUniqueId()));
        assertEquals(1, warnings.size());
        assertEquals("Could not show a dialog to " + p.getName() + ".", warnings.get(0).getMessage());
        assertInstanceOf(IllegalStateException.class, warnings.get(0).getThrown());
        server.getScheduler().performTicks(600 * 20 + 1);
        assertTrue(plainMessages(p).isEmpty());
    }
}
