package com.mcmiddleearth.minigames.listener;

import com.mcmiddleearth.guidebook.events.GuidebookSendEvent;
import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.bukkit.plugin.RegisteredListener;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Path;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuidebookListenerTest {

    private static boolean minigamesListens(MiniGamesPlugin plugin) {
        for (RegisteredListener rl : GuidebookSendEvent.getHandlerList().getRegisteredListeners()) {
            if (rl.getPlugin() == plugin) {
                return true;
            }
        }
        return false;
    }

    @Nested
    class WithGuidebook extends MiniGamesTest {

        @Override
        protected void beforeEnable(Path dataFolder) {
            MockBukkit.createMockPlugin("Guidebook");
        }

        private AbstractGame create(PlayerMock manager, String type, String name) {
            run(manager, "game create " + type + " " + name);
            return plugin.games().byName(name).orElseThrow();
        }

        @Test
        void geoGuessrPlayerSendIsCancelled() {
            PlayerMock host = player("Host1");
            PlayerMock guesser = player("Guess1");
            AbstractGame game = create(host, "geo", "G1");
            game.addPlayer(guesser);
            GuidebookSendEvent event = new GuidebookSendEvent(guesser, "welcome");
            server.getPluginManager().callEvent(event);
            assertTrue(event.isCancelled());
        }

        @Test
        void geoGuessrHostSendIsCancelled() {
            PlayerMock host = player("Host2");
            create(host, "geo", "G2");
            GuidebookSendEvent event = new GuidebookSendEvent(host, "welcome");
            server.getPluginManager().callEvent(event);
            assertTrue(event.isCancelled());
        }

        @Test
        void hideAndSeekPlayerSendIsNotCancelled() {
            PlayerMock host = player("Host3");
            AbstractGame game = create(host, "hide", "H1");
            game.addPlayer(host);
            GuidebookSendEvent event = new GuidebookSendEvent(host, "welcome");
            server.getPluginManager().callEvent(event);
            assertFalse(event.isCancelled());
        }

        @Test
        void playerOutsideAnyGameIsNotCancelled() {
            PlayerMock loner = player("Loner1");
            GuidebookSendEvent event = new GuidebookSendEvent(loner, "welcome");
            server.getPluginManager().callEvent(event);
            assertFalse(event.isCancelled());
        }

        @Test
        void listenerIsRegisteredWhenGuidebookIsThere() {
            assertTrue(minigamesListens(plugin));
        }
    }

    @Nested
    class WithoutGuidebook extends MiniGamesTest {

        @Test
        void noGuidebookMeansNoListener() {
            assertFalse(minigamesListens(plugin));
        }
    }

    @Test
    void eventClassCheckSaysYesHereAndNoForAMissingClass() {
        assertTrue(MiniGamesPlugin.guidebookEventAvailable(getClass().getClassLoader()));
        ClassLoader hiding = new ClassLoader(null) { };
        assertFalse(MiniGamesPlugin.guidebookEventAvailable(hiding));
    }

    @Test
    void noClassUsesGuidebookData() {
        JavaClasses classes = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.mcmiddleearth.minigames");
        noClasses().should().dependOnClassesThat().resideInAPackage("com.mcmiddleearth.guidebook.data..")
                .check(classes);
    }
}
