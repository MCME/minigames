package com.mcmiddleearth.minigames;

import com.mcmiddleearth.minigames.input.PaperDialogPort;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaFieldAccess;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaCall.Predicates.target;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.belongToAnyOf;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.name;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The 3.0 architecture, checked on the plugin's own classes (tests excluded): the APIs 3.0 removed stay removed, and
 * no class keeps state in a static field (spec §8, R7).
 */
class ArchitectureTest {

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        classes = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.mcmiddleearth.minigames");
    }

    /** 2.6.3's chat input went through Bukkit's Conversation API; 3.0 uses dialogs (spec §5.2). */
    @Test
    void noConversationApi() {
        noClasses().should().dependOnClassesThat().resideInAPackage("org.bukkit.conversations..")
                .check(classes);
    }

    /**
     * Text is Adventure components. The old {@code §} format survives only through {@code LegacyText} (R31), never
     * through Bukkit's or BungeeCord's ChatColor, including the ChatColor fields of PluginUtils' MessageUtil.
     */
    @Test
    void noChatColor() {
        noClasses().should().dependOnClassesThat()
                .haveFullyQualifiedName("org.bukkit.ChatColor")
                .orShould().dependOnClassesThat().haveFullyQualifiedName("net.md_5.bungee.api.ChatColor")
                .orShould().accessFieldWhere(fieldOfType("org.bukkit.ChatColor"))
                .check(classes);
    }

    /** No {@code §} is typed into the code: a {@code §} string is only ever made by {@code LegacyText} (R31). */
    @Test
    void noHandBuiltSectionSigns() throws IOException {
        List<String> found = new ArrayList<>();
        Pattern section = Pattern.compile("§|\\\\u00[aA]7");
        try (Stream<Path> sources = Files.walk(Path.of("src", "main", "java"))) {
            for (Path source : (Iterable<Path>) sources.filter(p -> p.toString().endsWith(".java"))::iterator) {
                String code = withoutComments(Files.readString(source));
                if (section.matcher(code).find()) {
                    found.add(source.getFileName().toString());
                }
            }
        }
        assertEquals(List.of(), found);
    }

    /** Drops block and line comments, so javadoc may still name the {@code §} format. */
    private static String withoutComments(String code) {
        return code.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
    }

    /** Guidebook's data class is Guidebook's own: 3.0 hides welcomes through its send event (Task 12). */
    @Test
    void noGuidebookData() {
        noClasses().should().dependOnClassesThat().resideInAPackage("com.mcmiddleearth.guidebook.data..")
                .check(classes);
    }

    /** No WorldGuard, no WorldEdit and no database: the warps are files now (Task 17). */
    @Test
    void noWorldGuardWorldEditOrSql() {
        noClasses().should().dependOnClassesThat().resideInAnyPackage("com.sk89q..", "java.sql..", "org.mariadb..")
                .check(classes);
    }

    /** Spec §8: no mutable static state. The plugin instance is the one static that changes, at enable and disable. */
    @Test
    void staticFieldsAreFinalExceptPluginInstance() {
        fields().that().areStatic()
                .and(not(name("pluginInstance").and(declaredIn(MiniGamesPlugin.class))))
                .should().beFinal()
                .check(classes);
    }

    /**
     * R7: a static final collection or map is mutable state all the same; 2.6.3's switch bug was a static final map.
     * Constants are enums, methods or instance fields.
     */
    @Test
    void noStaticCollectionsOrMaps() {
        noFields().that().areStatic()
                .should().haveRawType(assignableTo(Collection.class))
                .orShould().haveRawType(assignableTo(Map.class))
                .check(classes);
    }

    /** MockBukkit can't build Paper's dialogs, so Paper's dialog code is in one class, which the tests replace. */
    @Test
    void paperDialogsOnlyInPaperDialogPort() {
        noClasses().that(not(belongToAnyOf(PaperDialogPort.class)))
                .should().dependOnClassesThat().resideInAnyPackage("io.papermc.paper.dialog..",
                        "io.papermc.paper.registry.data.dialog..", "net.kyori.adventure.dialog..")
                .orShould().callMethodWhere(target(name("showDialog")))
                .orShould().callMethodWhere(target(name("closeDialog")))
                .check(classes);
    }

    /** M9: item names are Adventure components too; ItemMeta's deprecated {@code setDisplayName(String)} is not used. */
    @Test
    void noStringItemNames() {
        noClasses().should().callMethodWhere(DescribedPredicate.describe("ItemMeta.setDisplayName(String)",
                        call -> call.getTarget().getName().equals("setDisplayName")
                                && call.getTarget().getOwner().isAssignableTo(org.bukkit.inventory.meta.ItemMeta.class)))
                .check(classes);
    }

    private static DescribedPredicate<JavaFieldAccess> fieldOfType(String typeName) {
        return DescribedPredicate.describe("a field of type " + typeName,
                access -> access.getTarget().getRawType().getName().equals(typeName));
    }

    private static DescribedPredicate<com.tngtech.archunit.core.domain.JavaField> declaredIn(Class<?> owner) {
        return DescribedPredicate.describe("declared in " + owner.getSimpleName(),
                field -> field.getOwner().isEquivalentTo(owner));
    }
}
