package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.bukkit.command.PluginCommand;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DispatcherTest extends MiniGamesTest {

    static List<String> subcommands() {
        return new ArrayList<>(new TreeSet<>(new GameCommandExecutor().subcommandNames()));
    }

    @ParameterizedTest(name = "help {0}")
    @MethodSource("subcommands")
    void helpWorksForEverySubcommand(String subcommand) {
        PlayerMock manager = player("Mgr1");
        plainMessages(manager);

        assertDoesNotThrow(() -> run(manager, "game help " + subcommand));

        assertFalse(plainMessages(manager).isEmpty());
    }

    @Test
    void namespacedLabelWorks() {
        PlayerMock manager = player("Mgr1");

        run(manager, "minigames:game create hide h1");

        assertTrue(plugin.games().byName("h1").isPresent());
    }

    @Test
    void namespacedGcLabelWorks() {
        PlayerMock manager = player("Mgr1");
        run(manager, "game create hide h1");
        plainMessages(manager);

        run(manager, "minigames:gc hi");

        assertTrue(plainMessages(manager).contains("<Manager Mgr1> hi "));
    }

    @Test
    void noCommandCallsTheExecutor() {
        JavaClasses classes = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.mcmiddleearth.minigames");
        noClasses().that().resideInAPackage("..command..")
                .should().callMethod(PluginCommand.class, "getExecutor")
                .check(classes);
    }
}
