package com.mcmiddleearth.minigames;

import com.mcmiddleearth.minigames.data.HighscoreStore;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.data.QuizJson;
import com.mcmiddleearth.minigames.game.QuizGame;
import com.mcmiddleearth.minigames.geoGuessr.GeoGuessrAreas;
import com.mcmiddleearth.minigames.geoGuessr.GeoGuessrBlacklist;
import com.mcmiddleearth.minigames.geoGuessr.GeoGuessrSigns;
import com.mcmiddleearth.minigames.quizQuestion.AbstractQuestion;
import com.mcmiddleearth.minigames.quizQuestion.ChoiceQuestion;
import com.mcmiddleearth.minigames.quizQuestion.NumberQuestion;
import com.mcmiddleearth.minigames.raceCheckpoint.Checkpoint;
import com.mcmiddleearth.minigames.raceCheckpoint.CheckpointManager;
import com.mcmiddleearth.minigames.raceCheckpoint.RestoreCleanup;
import com.mcmiddleearth.minigames.testutil.LegacyReaders;
import com.mcmiddleearth.minigames.testutil.LogCapture;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Task 22, an optional compatibility run on copies of the production data. It runs only with
 * {@code -Dminigames.prodSamples=<folder>}: a folder with one subfolder per server, each an unpacked archive of that
 * server's {@code plugins/MiniGames} (the top path inside the archive may be {@code MiniGames/},
 * {@code plugins/MiniGames/} or {@code .}: the data root is the folder that holds {@code QuizQuestions},
 * {@code Races}, {@code Werewolf}, {@code GeoGuessr} or {@code GeoGuessrRestore}).
 * <p>
 * Each server is one dynamic test, so a failure names the server, and lists the files as paths relative to its data
 * root. The samples are never touched: a server's data is copied into the plugin's data folder of a fresh mock
 * server, every loader runs on that copy, and every rewrite goes to a JUnit temp folder, where the 2.6.3-style
 * readers of {@link LegacyReaders} read it back. The output is counts only: no file contents, question text, player
 * names or UUIDs. Expected log lines (a union WARN, a skipped table line) are captured and counted.
 * <p>
 * Besides the load, rewrite and re-read of every kind of file, each server also gets the rollout facts of the plan's
 * Task 22: {@code U+00A7} and control characters in the quiz data, the submitted questions {@code acceptquestions} would
 * refuse, the union against the last document of every multi-document submission file (R27), strict UTF-8 of the
 * question tables, and the restore files run through {@link RestoreCleanup} on a server with no world "world" (R25).
 */
class ProdSamplesTest extends MiniGamesTest {

    private static final String PROPERTY = "minigames.prodSamples";
    /** The section sign, spelled by code so that no tool and no file encoding can change it. */
    private static final char SECTION_SIGN = (char) 0xA7;
    private static final String[] ROOT_FOLDERS = {"QuizQuestions", "Races", "Werewolf", "GeoGuessr", "GeoGuessrRestore"};
    private static final UUID PROBE_UUID = UUID.nameUUIDFromBytes("prod-samples-probe".getBytes(StandardCharsets.UTF_8));

    @TempDir
    Path out;

    /** The distinct versions of questionTable.dat over all servers: sha256 to the number of servers that have it. */
    private final Map<String, Integer> tableVersions = new TreeMap<>();
    private final Map<String, Integer> tableServers = new TreeMap<>();

    // ------------------------------------------------------------------------------------------------ the factory

    @TestFactory
    Stream<DynamicTest> everyServer() throws IOException {
        String property = System.getProperty(PROPERTY);
        if (property == null || property.isBlank()) {
            // An assumption in the factory itself is not counted by surefire; an aborted dynamic test is a skip.
            return Stream.of(dynamicTest("production samples", () -> assumeTrue(false,
                    "set -D" + PROPERTY + "=<folder with one unpacked archive per server> to run")));
        }
        Path base = Path.of(property);
        assertTrue(Files.isDirectory(base), PROPERTY + " is not a folder");
        List<Path> servers;
        try (Stream<Path> children = Files.list(base)) {
            servers = children.filter(Files::isDirectory).sorted().toList();
        }
        assertFalse(servers.isEmpty(), PROPERTY + " holds no server folders");
        List<DynamicTest> tests = new ArrayList<>();
        for (Path serverFolder : servers) {
            tests.add(dynamicTest(serverFolder.getFileName().toString(), () -> checkServer(serverFolder)));
        }
        tests.add(dynamicTest("question table versions", this::tableVersionSummary));
        return tests.stream();
    }

    private void tableVersionSummary() {
        log("question tables: " + tableServers.size() + " servers, " + tableVersions.size()
                + " distinct versions by sha256");
        for (Map.Entry<String, Integer> version : tableVersions.entrySet()) {
            log("question table version " + version.getKey().substring(0, 12) + ": " + version.getValue()
                    + " servers");
        }
    }

    // ------------------------------------------------------------------------------------------------- one server

    private void checkServer(Path serverFolder) throws Exception {
        String serverName = serverFolder.getFileName().toString();
        Path root = findDataRoot(serverFolder).orElse(null);
        assertTrue(root != null, serverName + ": no data root (a folder holding one of " + Arrays.toString(ROOT_FOLDERS)
                + ") within 4 levels");

        // a fresh mock server with the plugin enabled and no world at all: RestoreCleanup must see no world "world"
        restartOnANewServer();
        assertTrue(server.getWorlds().isEmpty(), "the fresh server has a world");
        assertNull(server.getWorld("world"));
        Path data = dataFolder();
        wipe(data);
        Report report = new Report(serverName);
        copyTree(root, data, report);
        report.fact("data root: " + serverFolder.relativize(root).toString().replace('\\', '/'), 0);
        report.fact("files in the sample", countFiles(data));

        restoreFiles(report, data);

        WorldMock compat = server.addSimpleWorld("compat-world");
        Player manager = server.addPlayer("compat-manager");
        assertTrue(manager.getWorld().equals(compat), "the probe manager is in the probe world");

        Logger checkpointLog = Logger.getLogger(Checkpoint.class.getName());
        Logger quizLog = Logger.getLogger(QuizGame.class.getName());
        try (LogCapture log = LogCapture.of(plugin.getLogger(), checkpointLog, quizLog)) {
            quizTextFacts(report, data);
            Map<String, Integer> submissionUnion = submissionFiles(report, data, manager);
            pluginDataLoad(report, data, submissionUnion);
            quizJsonFiles(report, data, manager);
            questionTable(report, data, manager);
            races(report, data);
            markers(report, data, compat);
            highscores(report, data);
            geoGuessr(report, data, manager);
            report.fact("log WARNING lines", log.at(Level.WARNING).size());
            report.fact("log SEVERE lines", log.at(Level.SEVERE).size());
        }
        report.print();
        assertTrue(report.problems.isEmpty(), serverName + ": " + report.problems.size() + " problems:\n"
                + String.join("\n", report.problems));
    }

    // ----------------------------------------------------------------------------------------- restore files (R25)

    /**
     * Runs every {@code Races/restoreData*}{@code /**}{@code /*.res} through RestoreCleanup on a server with no
     * world: rpserver's name the world "world" (missing), mainworld's are cut short. Each file must end up moved to
     * {@code unreadable/} of its folder, with one WARN, as RestoreCleanupTest expects.
     */
    private void restoreFiles(Report r, Path data) throws IOException {
        Path races = data.resolve("Races");
        if (!Files.isDirectory(races)) {
            return;
        }
        List<Path> folders;
        try (Stream<Path> walk = Files.walk(races)) {
            folders = walk.filter(Files::isDirectory)
                    .filter(d -> !d.equals(races))
                    .filter(d -> races.relativize(d).getName(0).toString().startsWith("restoreData"))
                    .filter(d -> !hasPathElement(races.relativize(d), RestoreCleanupNames.UNREADABLE))
                    .filter(d -> !resFiles(d).isEmpty())
                    .sorted().toList();
        }
        Logger restoreLog = Logger.getLogger("ProdSamplesTest.restore." + System.nanoTime());
        for (Path folder : folders) {
            String rel = rel(data, folder);
            // Prod's boot cleanup reads only Races/restoreData (Checkpoint.restoreDir): that folder is asserted;
            // restoreData_sic* are run through and their outcomes counted.
            boolean strict = races.relativize(folder).toString().replace('\\', '/').equals("restoreData");
            List<String> names = resFiles(folder);
            int moved;
            List<LogRecord> records;
            try (LogCapture log = LogCapture.of(restoreLog)) {
                moved = RestoreCleanup.run(folder.toFile(), restoreLog);
                records = log.records();
            }
            long still = names.stream().filter(n -> Files.exists(folder.resolve(n))).count();
            long restored = names.size() - moved - still;
            String group = strict ? "restore files" : "restore files in restoreData_sic*";
            r.fact(group, names.size());
            r.fact(group + ": moved aside", moved);
            r.fact(group + ": restored", restored);
            r.fact(group + ": other (still in the folder)", still);
            Pattern cause = Pattern.compile("can't be restored \\((\\w+)");
            for (LogRecord record : records) {
                Matcher matcher = cause.matcher(record.getMessage());
                r.fact("restore cause " + (matcher.find() ? matcher.group(1) : "other") + (strict ? "" : " (sic)"), 1);
            }
            if (!strict) {
                continue;
            }
            if (moved != names.size()) {
                r.problem(rel, "RestoreCleanup moved " + moved + " of " + names.size() + " restore files aside");
            }
            if (still > 0) {
                r.problem(rel, still + " restore files are still in their folder");
            }
            long inUnreadable = Files.isDirectory(folder.resolve("unreadable"))
                    ? countFiles(folder.resolve("unreadable")) : 0;
            if (inUnreadable != names.size()) {
                r.problem(rel, "unreadable/ holds " + inUnreadable + " files, expected " + names.size());
            }
            long warnings = records.stream().filter(x -> x.getLevel() == Level.WARNING).count();
            long others = records.size() - warnings;
            if (warnings != names.size() || others != 0) {
                r.problem(rel, "expected " + names.size() + " WARN lines and nothing else, got " + warnings + " WARN and "
                        + others + " other");
            }
        }
    }

    private static boolean hasPathElement(Path relative, String element) {
        for (Path part : relative) {
            if (part.toString().equals(element)) {
                return true;
            }
        }
        return false;
    }

    private static List<String> resFiles(Path folder) {
        File[] files = folder.toFile().listFiles(f -> f.isFile() && f.getName().endsWith(".res"));
        List<String> names = new ArrayList<>();
        if (files != null) {
            for (File file : files) {
                names.add(file.getName());
            }
        }
        names.sort(Comparator.naturalOrder());
        return names;
    }

    /** RestoreCleanup keeps its folder name package-private, so it is spelled here. */
    private static final class RestoreCleanupNames {
        static final String UNREADABLE = "unreadable";
    }

    // --------------------------------------------------------------------- section signs and control characters, UTF-8 (facts)

    /**
     * Counts, and never fails on, {@code U+00A7} and control characters in the quiz data (progress.md lines 153 and 302).
     * Tab, LF and CR are line ends and formatting, so they don't count. The question tables must be valid UTF-8.
     */
    private void quizTextFacts(Report r, Path data) throws IOException {
        Path quiz = data.resolve("QuizQuestions");
        if (!Files.isDirectory(quiz)) {
            return;
        }
        for (Path file : filesUnder(quiz)) {
            String name = file.getFileName().toString();
            boolean table = name.equals("questionTable.dat");
            boolean categories = name.equals("questionCategories.dat");
            boolean json = name.endsWith(".json");
            if (!table && !categories && !json) {
                continue;
            }
            String kind = table ? "table" : categories ? "categories"
                    : QuizJson.isSubmissionFile(name) ? "submission" : "quiz json";
            byte[] bytes = Files.readAllBytes(file);
            long signs;
            long controls;
            if (json) {
                // json-simple escapes control characters as a backslash-u code, so the raw text hides them:
                // count the strings as parsed
                long[] counted = parsedStringCounts(file);
                signs = counted[0];
                controls = counted[1];
            } else {
                String text = new String(bytes, StandardCharsets.UTF_8);
                signs = text.chars().filter(c -> c == SECTION_SIGN).count();
                controls = text.chars().filter(ProdSamplesTest::isControl).count();
            }
            r.fact("section signs (U+00A7) in " + kind, signs);
            r.fact("control characters in " + kind, controls);
            if (signs > 0) {
                r.fact("files with section signs in " + kind, 1);
            }
            if (controls > 0) {
                r.fact("files with control characters in " + kind, 1);
            }
            boolean validUtf8 = isStrictUtf8(bytes);
            if (table) {
                r.fact("question tables", 1);
                if (!validUtf8) {
                    r.problem(shown(data, file), "questionTable.dat is not valid UTF-8");
                }
                String sha = sha256(bytes);
                tableVersions.merge(sha, 1, Integer::sum);
                tableServers.merge(r.server, 1, Integer::sum);
                r.fact("question table version " + sha.substring(0, 12), 1);
            } else if (!validUtf8) {
                r.fact("files that are not valid UTF-8 in " + kind, 1);
            }
        }
    }

    /** {section signs, control characters} in every string of every document of a JSON file, as parsed. */
    private static long[] parsedStringCounts(Path file) throws IOException {
        long[] counts = new long[2];
        Logger probe = Logger.getLogger("ProdSamplesTest.parsed." + System.nanoTime());
        try (LogCapture capture = LogCapture.of(probe)) {
            if (Files.size(file) > 0) {
                countStrings(QuizJson.readUnion(file, probe).questions(), counts);
            }
        } catch (Exception e) {
            // a file with no complete document has nothing parsed to count
            counts[0] = 0;
            counts[1] = 0;
        }
        return counts;
    }

    private static void countStrings(Object json, long[] counts) {
        if (json instanceof String text) {
            counts[0] += text.chars().filter(c -> c == SECTION_SIGN).count();
            counts[1] += text.chars().filter(ProdSamplesTest::isControl).count();
        } else if (json instanceof JSONObject object) {
            object.values().forEach(v -> countStrings(v, counts));
        } else if (json instanceof JSONArray array) {
            array.forEach(v -> countStrings(v, counts));
        }
    }

    private static boolean isControl(int c) {
        boolean lineEndOrTab = c == '\t' || c == '\n' || c == '\r';
        return !lineEndOrTab && (c < 0x20 || (c >= 0x7F && c <= 0x9F));
    }

    private static boolean isStrictUtf8(byte[] bytes) {
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            decoder.decode(ByteBuffer.wrap(bytes));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            StringBuilder hex = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(bytes)) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ----------------------------------------------------------------- submission files (R27, R35 b) and the load

    /**
     * Every submission file ({@code submitted.json}, {@code r*.json}): the union of its documents against the last
     * document, and the questions {@code acceptquestions} would refuse for a {@code ;} or a line break. Returns the
     * union size by file name.
     */
    private Map<String, Integer> submissionFiles(Report r, Path data, Player manager) throws IOException {
        Map<String, Integer> unions = new HashMap<>();
        Path quiz = data.resolve("QuizQuestions");
        if (!Files.isDirectory(quiz)) {
            return unions;
        }
        Logger probe = Logger.getLogger("ProdSamplesTest.submissions." + System.nanoTime());
        int index = 0;
        for (Path file : filesUnder(quiz)) {
            String name = file.getFileName().toString();
            if (!QuizJson.isSubmissionFile(name)) {
                continue;
            }
            String rel = rel(data, file);
            String shown = shown(data, file);
            r.fact("submission files", 1);
            if (Files.size(file) == 0) {
                r.fact("empty submission files", 1);
                continue;
            }
            int union;
            int documents;
            int last = -1;
            boolean cutOff;
            try (LogCapture capture = LogCapture.of(probe)) {
                QuizJson.Union read = QuizJson.readUnion(file, probe);
                union = read.questions().size();
                cutOff = read.incomplete();
                documents = documentsIn(capture.messagesAtLeast(Level.WARNING));
                try {
                    last = ((JSONArray) QuizJson.readLast(file, probe).get("questions")).size();
                } catch (Exception e) {
                    last = -1;
                }
                if (union >= 0 && last >= 0 && union < last) {
                    r.problem(shown, "the union of the documents holds " + union + " questions, fewer than the last "
                            + "document's " + last);
                }
                String note = "submission file " + rel + ": documents=" + documents + " union=" + union
                        + " last=" + (last >= 0 ? String.valueOf(last) : "unreadable") + (cutOff ? " cut-off" : "");
                if (documents > 1 || cutOff) {
                    r.fact("multi-document submission files", 1);
                    r.note(note);
                }
                // the questions' own fields, scanned in the JSON the way the brief words it
                int scanned = 0;
                for (Object question : read.questions()) {
                    if (holdsSeparatorOrBreak(question)) {
                        scanned++;
                    }
                }
                // and the check acceptquestions makes
                QuizGame game = new QuizGame(manager, "submission-" + index++);
                game.loadSubmissionFile(file.toFile());
                int refused = game.questionsTheTableCantHold().size();
                r.fact("submitted questions", game.countQuestions());
                r.fact("submitted questions with ';' or a line break", scanned);
                if (game.countQuestions() != union) {
                    r.problem(shown, "loaded " + game.countQuestions() + " questions, the union holds " + union);
                }
                if (refused != scanned) {
                    r.problem(shown, "acceptquestions would refuse " + refused + " questions, the fields scan finds "
                            + scanned);
                }
                unions.put(file.getFileName().toString(), union);
            } catch (Exception e) {
                r.problem(shown, "submission file can't be read (" + rootCause(e) + ")");
            }
        }
        return unions;
    }

    private static int documentsIn(List<String> warnings) {
        Pattern holds = Pattern.compile("holds (\\d+) ");
        for (String warning : warnings) {
            Matcher matcher = holds.matcher(warning);
            if (matcher.find()) {
                return Integer.parseInt(matcher.group(1));
            }
        }
        return 1;
    }

    /** True when any text in the question holds the table separator or a line break (R35 b). */
    private static boolean holdsSeparatorOrBreak(Object json) {
        if (json instanceof String text) {
            return text.chars().anyMatch(c -> c == ';' || c == '\n' || c == '\r' || c == 0x85 || c == 0x2028
                    || c == 0x2029);
        }
        if (json instanceof JSONObject object) {
            return object.values().stream().anyMatch(ProdSamplesTest::holdsSeparatorOrBreak);
        }
        if (json instanceof JSONArray array) {
            return array.stream().anyMatch(ProdSamplesTest::holdsSeparatorOrBreak);
        }
        return false;
    }

    /** The boot load: categories, submitted.json (a union load that must not set the file aside) and the Werewolf roles. */
    private void pluginDataLoad(Report r, Path data, Map<String, Integer> unions) throws IOException {
        Path submitted = data.resolve("QuizQuestions").resolve("submitted.json");
        boolean hadSubmitted = Files.exists(submitted) && Files.size(submitted) > 0;
        PluginData.load();
        r.fact("PluginData.load runs", 1);
        r.fact("category lines", PluginData.getQuestionCategories().size());
        if (hadSubmitted) {
            if (!Files.exists(submitted)) {
                r.problem("QuizQuestions/submitted.json", "the boot load set the file aside");
            } else if (plugin.submissions().countQuestions() != unions.getOrDefault("submitted.json", -1)) {
                r.problem("QuizQuestions/submitted.json", "the boot load holds " + plugin.submissions().countQuestions()
                        + " questions, the union holds " + unions.get("submitted.json"));
            }
            if (PluginData.submissionsReadOnly()) {
                r.problem("QuizQuestions/submitted.json", "submissions are read-only after the boot load");
            }
        }
        Path config = data.resolve("Werewolf").resolve("werewolfConfig.yml");
        if (Files.exists(config)) {
            int roles = new com.mcmiddleearth.minigames.werewolf.WerewolfRoles().getRoles().size();
            r.loaded("werewolf config");
            r.fact("werewolf roles", roles);
            if (Files.size(config) == 0) {
                r.fact("empty werewolf configs", 1);
                if (roles != 0) {
                    r.problem(shown(data, config), "an empty file gave " + roles + " roles");
                }
            } else if (roles == 0) {
                r.problem(shown(data, config), "a file with content gave no roles");
            }
            // 3.0 only reads this file: there is no writer to run
        }
    }

    // --------------------------------------------------------------------------------------------- quiz JSON files

    private void quizJsonFiles(Report r, Path data, Player manager) throws IOException {
        Path quiz = data.resolve("QuizQuestions");
        if (!Files.isDirectory(quiz)) {
            return;
        }
        Logger probe = Logger.getLogger("ProdSamplesTest.quiz." + System.nanoTime());
        for (Path file : filesUnder(quiz)) {
            String name = file.getFileName().toString();
            if (!name.endsWith(".json")) {
                continue;
            }
            String rel = rel(data, file);
            String shown = shown(data, file);
            boolean submission = QuizJson.isSubmissionFile(name);
            String kind = submission ? "submission json" : "quiz json";
            if (Files.size(file) == 0) {
                r.fact("empty " + kind + " files", 1);
                continue;
            }
            List<AbstractQuestion> questions = new ArrayList<>();
            String description = "";
            try (LogCapture capture = LogCapture.of(probe)) {
                if (submission) {
                    QuizGame.loadSubmissionFile(file.toFile(), questions);
                } else {
                    QuizGame.loadQuestionsFromJson(file.toFile(), questions);
                    Object found = QuizJson.readLast(file, probe).get("description");
                    description = found instanceof String text ? text : "";
                    if (documentsIn(capture.messagesAtLeast(Level.WARNING)) > 1) {
                        r.fact("multi-document quiz files (the last one loads)", 1);
                    }
                }
            } catch (Exception e) {
                r.problem(shown, kind + " can't be loaded (" + rootCause(e) + ")");
                continue;
            }
            r.loaded(kind);
            r.fact(kind + " questions", questions.size());
            Path written = out.resolve(r.server).resolve(rel);
            try {
                Files.createDirectories(written.getParent());
                QuizGame.saveQuestionsToJson(written.toFile(), description, questions);
                r.rewritten(kind);
                int legacy = LegacyReaders.quizQuestionCount(written);
                List<AbstractQuestion> again = new ArrayList<>();
                if (submission) {
                    QuizGame.loadSubmissionFile(written.toFile(), again);
                } else {
                    QuizGame.loadQuestionsFromJson(written.toFile(), again);
                }
                if (legacy != questions.size()) {
                    r.problem(shown, "2.6.3's reader finds " + legacy + " questions in the rewrite, expected "
                            + questions.size());
                } else if (!signature(questions).equals(signature(again))) {
                    r.problem(shown, "the rewrite loads other questions than the original");
                } else {
                    r.reread(kind);
                }
            } catch (Exception e) {
                r.problem(shown, kind + " can't be rewritten and read back (" + rootCause(e) + ")");
            }
        }
    }

    private static List<String> signature(List<AbstractQuestion> questions) {
        List<String> out = new ArrayList<>();
        for (AbstractQuestion q : questions) {
            StringBuilder line = new StringBuilder().append(q.getType()).append('|').append(q.getCategories())
                    .append('|').append(q.getQuestion()).append('|').append(q.getCorrectAnswer());
            if (q instanceof ChoiceQuestion choice) {
                line.append('|').append(Arrays.toString(choice.getAnswers()));
            }
            if (q instanceof NumberQuestion number) {
                line.append('|').append(number.getPrecision());
            }
            out.add(line.toString());
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------- question table

    private void questionTable(Report r, Path data, Player manager) throws IOException {
        Path table = data.resolve("QuizQuestions").resolve("questionTable.dat");
        if (!Files.exists(table)) {
            return;
        }
        String rel = rel(data, table);
            String shown = shown(data, table);
        Logger quizLog = Logger.getLogger(QuizGame.class.getName());
        QuizGame first = new QuizGame(manager, "table-1");
        int skipped;
        try (LogCapture capture = LogCapture.of(quizLog)) {
            first.loadQuestionsFromDataFile(table.toFile(), "all", true, Integer.MAX_VALUE);
            skipped = (int) capture.at(Level.SEVERE).size();
        } catch (Exception e) {
            r.problem(shown, "question table can't be loaded (" + rootCause(e) + ")");
            return;
        }
        r.loaded("question table");
        r.fact("table questions loaded", first.countQuestions());
        r.fact("table lines skipped", skipped);
        if (first.countQuestions() == 0 && Files.size(table) > 0) {
            r.problem(shown, "no question loaded from a table with content");
            return;
        }
        Path written = out.resolve(r.server).resolve(rel);
        Files.createDirectories(written.getParent());
        Files.copy(table, written, StandardCopyOption.REPLACE_EXISTING);
        try {
            first.saveQuestionsToDataFile(written.toFile());
            r.rewritten("question table");
            QuizGame second = new QuizGame(manager, "table-2");
            try (LogCapture capture = LogCapture.of(quizLog)) {
                second.loadQuestionsFromDataFile(written.toFile(), "all", true, Integer.MAX_VALUE);
            }
            Map<Integer, String> before = byId(first.getQuestions());
            Map<Integer, String> after = byId(second.getQuestions());
            if (lineCount(table) != lineCount(written)) {
                r.problem(shown, "the rewrite has " + lineCount(written) + " lines, the original " + lineCount(table));
            } else if (!before.equals(after)) {
                r.problem(shown, "the rewritten table loads other questions than the original");
            } else {
                r.reread("question table");
            }
        } catch (Exception e) {
            r.problem(shown, "question table can't be rewritten and read back (" + rootCause(e) + ")");
        }
    }

    private static Map<Integer, String> byId(List<AbstractQuestion> questions) {
        Map<Integer, String> map = new TreeMap<>();
        for (AbstractQuestion q : questions) {
            map.put(q.getId(), signature(List.of(q)).get(0));
        }
        return map;
    }

    private static int lineCount(Path file) throws IOException {
        int lines = 0;
        try (java.util.Scanner reader = new java.util.Scanner(file.toFile(), StandardCharsets.UTF_8)) {
            while (reader.hasNext()) {
                reader.nextLine();
                lines++;
            }
        }
        return lines;
    }

    // ------------------------------------------------------------------------------------------------------ races

    /**
     * 3.0 reads a race file's locations with {@code CheckpointManager.readLocation}, and writes it with
     * {@code saveRace}. MockBukkit can't place the markers a full {@code loadRace} places, so the locations are read
     * the 3.0 way, written the 3.0 way, and read back by the 2.6.3 readers and by 3.0.
     */
    private void races(Report r, Path data) throws Exception {
        Path races = data.resolve("Races");
        if (!Files.isDirectory(races)) {
            return;
        }
        Path markerDir = races.resolve("markerData");
        List<Path> files;
        try (Stream<Path> list = Files.list(races)) {
            files = list.filter(Files::isRegularFile).filter(f -> f.getFileName().toString().endsWith(".json"))
                    .sorted().toList();
        }
        Map<Path, JSONObject> documents = new LinkedHashMap<>();
        Set<String> worlds = new TreeSet<>();
        for (Path file : files) {
            try {
                JSONObject document = (JSONObject) new JSONParser().parse(Files.readString(file, StandardCharsets.UTF_8));
                documents.put(file, document);
                collectWorlds(document, worlds);
            } catch (Exception e) {
                r.problem(shown(data, file), "race file can't be parsed (" + rootCause(e) + ")");
            }
        }
        for (String world : worlds) {
            if (server.getWorld(world) == null) {
                server.addSimpleWorld(world);
                r.fact("race worlds made for the run", 1);
            }
        }
        for (Map.Entry<Path, JSONObject> entry : documents.entrySet()) {
            Path file = entry.getKey();
            String rel = rel(data, file);
            String shown = shown(data, file);
            try {
                JSONObject document = entry.getValue();
                String stem = file.getFileName().toString().replaceFirst("\\.json$", "");
                JSONObject jStart = (JSONObject) document.get("start");
                JSONObject jFinish = (JSONObject) document.get("finish");
                JSONArray jChecks = (JSONArray) document.get("checkpoints");
                r.loaded("race");
                r.fact("race checkpoints", jChecks.size());
                CheckpointManager manager = new CheckpointManager(stem);
                Internals.setStart(manager, Internals.withoutPlacing(Internals.readLocation(jStart), stem + "Start",
                        markerOf(jStart)));
                Internals.setFinish(manager, Internals.withoutPlacing(Internals.readLocation(jFinish), stem + "Finish",
                        markerOf(jFinish)));
                int number = 0;
                boolean missingMarker = !Files.exists(markerDir.resolve(markerOf(jStart) + ".mkr"))
                        || !Files.exists(markerDir.resolve(markerOf(jFinish) + ".mkr"));
                for (Object check : jChecks) {
                    JSONObject jCheck = (JSONObject) check;
                    manager.getCheckpoints().add(Internals.withoutPlacing(Internals.readLocation(jCheck),
                            stem + "Check" + (++number), markerOf(jCheck)));
                    missingMarker |= !Files.exists(markerDir.resolve(markerOf(jCheck) + ".mkr"));
                }
                if (missingMarker) {
                    r.fact("races naming a marker with no .mkr file", 1);
                }
                Path written = out.resolve(r.server).resolve(rel);
                Files.createDirectories(written.getParent());
                Object description = document.get("description");
                manager.saveRace(written.toFile(), description instanceof String text ? text : null);
                r.rewritten("race");

                JSONObject back = LegacyReaders.wholeFileDocument(written);
                int locations = LegacyReaders.readAllRaceLocations(back);
                JSONArray backChecks = (JSONArray) back.get("checkpoints");
                if (locations != 2 + jChecks.size() || backChecks.size() != jChecks.size()) {
                    r.problem(shown, "2.6.3's reader finds " + locations + " locations in the rewrite, expected "
                            + (2 + jChecks.size()));
                    continue;
                }
                String difference = sameCheckpoint(jStart, (JSONObject) back.get("start"));
                if (difference == null) {
                    difference = sameCheckpoint(jFinish, (JSONObject) back.get("finish"));
                }
                for (int i = 0; difference == null && i < jChecks.size(); i++) {
                    difference = sameCheckpoint((JSONObject) jChecks.get(i), (JSONObject) backChecks.get(i));
                }
                if (difference == null && !Objects.equals(description instanceof String ? description : null,
                        back.get("description"))) {
                    difference = "description";
                }
                if (difference != null) {
                    r.problem(shown, "the rewrite differs from the original in its " + difference);
                } else {
                    r.reread("race");
                }
            } catch (Exception e) {
                r.problem(shown, "race can't be loaded, rewritten and read back (" + rootCause(e) + ")");
            }
        }
    }

    private static void collectWorlds(JSONObject race, Set<String> worlds) {
        List<Object> checkpoints = new ArrayList<>();
        checkpoints.add(race.get("start"));
        checkpoints.add(race.get("finish"));
        checkpoints.addAll((JSONArray) race.get("checkpoints"));
        for (Object checkpoint : checkpoints) {
            Object location = ((JSONObject) checkpoint).get("location");
            Object world = ((JSONObject) location).get("world");
            if (world instanceof String name) {
                worlds.add(name);
            }
        }
    }

    private static String markerOf(Object checkpoint) {
        Object marker = ((JSONObject) checkpoint).get("marker");
        return marker instanceof String name ? name : "default";
    }

    /** Null when the written checkpoint holds what the original held, else the name of the first difference. */
    private static String sameCheckpoint(JSONObject original, JSONObject written) {
        JSONObject location = (JSONObject) original.get("location");
        double[] back = LegacyReaders.raceLocation(written);
        String[] keys = {"x", "y", "z", "pitch", "yaw"};
        for (int i = 0; i < keys.length; i++) {
            // the angles are floats in 3.0 and may be longer doubles in the file
            double tolerance = i < 3 ? 0 : 1e-3;
            if (Math.abs(((Number) location.get(keys[i])).doubleValue() - back[i]) > tolerance) {
                return "location " + keys[i];
            }
        }
        if (!Objects.equals(location.get("world"), ((JSONObject) written.get("location")).get("world"))) {
            return "world";
        }
        if (!markerOf(original).equals(written.get("marker"))) {
            return "marker";
        }
        Location again = Internals.readLocation(written);
        Location first = Internals.readLocation(original);
        return Objects.equals(first, again) ? null : "location after a 3.0 re-read";
    }

    // --------------------------------------------------------------------------------------------------- markers

    private void markers(Report r, Path data, WorldMock world) throws IOException {
        Path races = data.resolve("Races");
        if (!Files.isDirectory(races)) {
            return;
        }
        Path markerDir = races.resolve("markerData");
        if (Files.isDirectory(markerDir)) {
            List<Path> files;
            try (Stream<Path> list = Files.list(markerDir)) {
                files = list.filter(Files::isRegularFile).filter(f -> f.getFileName().toString().endsWith(".mkr"))
                        .sorted().toList();
            }
            Location spot = new Location(world, 0, 100, 0);
            for (Path file : files) {
                String stem = file.getFileName().toString().replaceFirst("\\.mkr$", "");
                try {
                    Checkpoint checkpoint = Internals.withoutPlacing(spot, "probe", stem);
                    boolean readable = Internals.loadMarker(checkpoint);
                    if (readable) {
                        r.loaded("marker");
                        r.fact("marker blocks", Internals.markerBlocks(checkpoint));
                        // 3.0 never rewrites a marker file it reads (MarkerFormatTest): there is nothing to write
                    } else {
                        r.problem(shown(data, file), "3.0 can't read the marker (the load logged why)");
                    }
                } catch (RuntimeException e) {
                    if (rootCause(e).contains("Unimplemented")) {
                        r.fact("markers MockBukkit can't hold", 1);
                    } else {
                        r.problem(shown(data, file), "marker load failed (" + rootCause(e) + ")");
                    }
                }
            }
        }
        long others;
        try (Stream<Path> walk = Files.walk(races)) {
            others = walk.filter(Files::isRegularFile).filter(f -> f.getFileName().toString().endsWith(".mkr"))
                    .filter(f -> !f.getParent().equals(markerDir)).count();
        }
        if (others > 0) {
            r.fact("marker files outside Races/markerData (3.0 doesn't read them)", others);
        }
    }

    // ----------------------------------------------------------------------------------------------- high scores

    private void highscores(Report r, Path data) throws IOException {
        Path folder = data.resolve("Highscore");
        if (!Files.isDirectory(folder)) {
            return;
        }
        Path wins = folder.resolve("highscore.yml");
        Path times = folder.resolve("racetime.yml");
        Set<String> winKeys = Files.exists(wins) ? LegacyReaders.yaml(wins.toFile()).getKeys(true) : Set.of();
        Set<String> timeKeys = Files.exists(times) ? LegacyReaders.yaml(times.toFile()).getKeys(true) : Set.of();
        Path copy = out.resolve(r.server).resolve("Highscore");
        Files.createDirectories(copy);
        for (Path file : List.of(wins, times)) {
            if (Files.exists(file)) {
                Files.copy(file, copy.resolve(file.getFileName()), StandardCopyOption.REPLACE_EXISTING);
            }
        }
        Logger probe = Logger.getLogger("ProdSamplesTest.highscore." + System.nanoTime());
        List<LogRecord> records;
        try (LogCapture capture = LogCapture.of(probe)) {
            HighscoreStore store = new HighscoreStore(copy, probe);
            if (Files.exists(wins)) {
                r.loaded("highscore.yml");
            }
            if (Files.exists(times)) {
                r.loaded("racetime.yml");
                r.fact("races in racetime.yml", LegacyReaders.yaml(times.toFile()).getKeys(false).size());
            }
            store.setQuizWin(PROBE_UUID);
            store.addRace("probe-race", PROBE_UUID);
            store.setRacePersonalBest("probe-race", PROBE_UUID, 75);
            store.setRaceRecord("probe-race", PROBE_UUID, 61);
            records = capture.records();
        }
        if (records.stream().anyMatch(x -> x.getLevel().intValue() >= Level.SEVERE.intValue())) {
            r.problem("Highscore", "a high score file could not be read or saved");
            return;
        }
        r.rewritten("highscore.yml");
        r.rewritten("racetime.yml");
        YamlConfiguration winsBack = LegacyReaders.yaml(copy.resolve("highscore.yml").toFile());
        YamlConfiguration timesBack = LegacyReaders.yaml(copy.resolve("racetime.yml").toFile());
        if (LegacyReaders.wins(winsBack, "quiz", PROBE_UUID) != 1 || !winsBack.getKeys(true).containsAll(winKeys)) {
            r.problem("Highscore/highscore.yml", "2.6.3's reader doesn't find the new win, or an old entry is gone");
        } else {
            r.reread("highscore.yml");
        }
        if (LegacyReaders.racePersonalBest(timesBack, "probe-race", PROBE_UUID) != 75
                || LegacyReaders.raceBestTime(timesBack, "probe-race") != 61
                || !PROBE_UUID.toString().equals(LegacyReaders.raceBestHolder(timesBack, "probe-race"))
                || !timesBack.getKeys(true).containsAll(timeKeys)) {
            r.problem("Highscore/racetime.yml", "2.6.3's reader doesn't find the new time, or an old entry is gone");
        } else {
            r.reread("racetime.yml");
        }
    }

    // ------------------------------------------------------------------------------------------------ GeoGuessr

    private void geoGuessr(Report r, Path data, Player manager) throws IOException {
        Path blacklist = data.resolve("GeoGuessr").resolve("blacklist.yml");
        if (Files.exists(blacklist)) {
            Map<String, Object> before = LegacyReaders.yaml(blacklist.toFile()).getValues(false);
            GeoGuessrBlacklist list = new GeoGuessrBlacklist();
            r.loaded("blacklist.yml");
            r.fact("blacklisted warps", list.show().size());
            if (list.show().size() != before.size()) {
                r.problem(shown(data, blacklist), "3.0 shows " + list.show().size() + " entries, the file holds "
                        + before.size());
            }
            if (Files.size(blacklist) == 0) {
                r.fact("empty blacklist files", 1);
            }
            list.add("probe-warp");
            r.rewritten("blacklist.yml");
            Map<String, Object> after = LegacyReaders.yaml(blacklist.toFile()).getValues(false);
            if (after.size() != before.size() + 1 || !after.entrySet().containsAll(before.entrySet())) {
                r.problem(shown(data, blacklist), "the rewrite lost or changed an entry");
            } else {
                r.reread("blacklist.yml");
            }
        }

        Path areas = data.resolve("GeoGuessr").resolve("areas.yml");
        if (Files.exists(areas)) {
            r.loaded("areas.yml");
            for (String area : LegacyReaders.yaml(areas.toFile()).getKeys(false)) {
                GeoGuessrAreas reader = new GeoGuessrAreas(area);
                r.fact("areas", 1);
                if (!reader.containsArea(area)) {
                    r.problem(shown(data, areas), "an area key is not found by 3.0");
                } else if (reader.getName() == null) {
                    r.fact("areas with no name", 1);
                } else {
                    reader.x1();
                    reader.x2();
                    reader.z1();
                    reader.z2();
                }
            }
            // 3.0 only reads this file: there is no writer to run
        }

        Path restore = data.resolve("GeoGuessrRestore").resolve("restoreGeo.yml");
        if (Files.exists(restore)) {
            List<List<Object>> before = signEntries(restore);
            r.loaded("restoreGeo.yml");
            r.fact("sign entries in restoreGeo.yml", before.size());
            if (Files.size(restore) == 0) {
                r.fact("empty restoreGeo files", 1);
            }
            // The world is the manager's: its blocks are no signs, so every entry is skipped and written back.
            int skipped = GeoGuessrSigns.restoreSigns(manager);
            r.rewritten("restoreGeo.yml");
            r.fact("sign entries skipped (no sign there)", skipped);
            List<List<Object>> after = signEntries(restore);
            if (!before.equals(after)) {
                r.problem(shown(data, restore), "the rewrite holds " + after.size() + " entries, which differ from the "
                        + "original's " + before.size());
            } else {
                r.reread("restoreGeo.yml");
            }
        }
    }

    /** The entries '0', '1', ... until one is missing, as 2.6.3's reader walks them: x, y, z and the four lines. */
    private static List<List<Object>> signEntries(Path file) {
        YamlConfiguration config = LegacyReaders.yaml(file.toFile());
        List<List<Object>> entries = new ArrayList<>();
        for (int i = 0; config.contains(String.valueOf(i)); i++) {
            ConfigurationSection entry = config.getConfigurationSection(String.valueOf(i));
            List<Object> values = new ArrayList<>();
            if (entry != null) {
                for (String key : List.of("x", "y", "z", "0", "1", "2", "3")) {
                    values.add(entry.get(key));
                }
            }
            entries.add(values);
        }
        return entries;
    }

    // --------------------------------------------------------------------------------------------------- helpers

    private static Optional<Path> findDataRoot(Path serverFolder) throws IOException {
        try (Stream<Path> walk = Files.walk(serverFolder, 4)) {
            return walk.filter(Files::isDirectory)
                    .filter(folder -> Arrays.stream(ROOT_FOLDERS).anyMatch(name -> Files.isDirectory(folder.resolve(name))))
                    .min(Comparator.comparingInt(Path::getNameCount).thenComparing(Comparator.naturalOrder()));
        }
    }

    private static void wipe(Path folder) throws IOException {
        try (Stream<Path> walk = Files.walk(folder)) {
            for (Path path : (Iterable<Path>) walk.sorted(Comparator.reverseOrder())::iterator) {
                if (!path.equals(folder)) {
                    Files.delete(path);
                }
            }
        }
    }

    /** Copies the tree, following links (an archive made with {@code tar -h} holds none). */
    private static void copyTree(Path from, Path to, Report report) throws IOException {
        Files.walkFileTree(from, EnumSet.of(FileVisitOption.FOLLOW_LINKS), Integer.MAX_VALUE,
                new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                        Files.createDirectories(to.resolve(from.relativize(dir).toString()));
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                        Files.copy(file, to.resolve(from.relativize(file).toString()),
                                StandardCopyOption.REPLACE_EXISTING);
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFileFailed(Path file, IOException exc) {
                        report.fact("entries that could not be copied", 1);
                        return FileVisitResult.CONTINUE;
                    }
                });
    }

    private static long countFiles(Path folder) throws IOException {
        try (Stream<Path> walk = Files.walk(folder)) {
            return walk.filter(Files::isRegularFile).count();
        }
    }

    private static List<Path> filesUnder(Path folder) throws IOException {
        try (Stream<Path> walk = Files.walk(folder)) {
            return walk.filter(Files::isRegularFile).sorted().toList();
        }
    }

    private static final Set<String> FIXED_NAMES = Set.of("questionTable.dat", "questionCategories.dat",
            "submitted.json", "werewolfConfig.yml", "blacklist.yml", "areas.yml", "restoreGeo.yml", "highscore.yml",
            "racetime.yml");

    /**
     * What a failure may print for a file: its relative path when the plugin fixes the name, else only its folder and
     * its place among the folder's files of that extension. File names in a sample can be player names.
     */
    private static String shown(Path root, Path file) {
        String name = file.getFileName().toString();
        if (FIXED_NAMES.contains(name) || QuizJson.isSubmissionFile(name)) {
            return rel(root, file);
        }
        String extension = name.contains(".") ? name.substring(name.lastIndexOf('.')) : "";
        List<String> same = new ArrayList<>();
        File[] siblings = file.getParent().toFile().listFiles(f -> f.isFile() && f.getName().endsWith(extension));
        if (siblings != null) {
            for (File sibling : siblings) {
                same.add(sibling.getName());
            }
        }
        same.sort(Comparator.naturalOrder());
        return rel(root, file.getParent()) + "/<" + extension + " file " + (same.indexOf(name) + 1) + " of "
                + same.size() + ">";
    }

    private static String rel(Path root, Path file) {
        return root.relativize(file).toString().replace('\\', '/');
    }

    /** The class of the innermost cause: never its message, which may quote the data. */
    private static String rootCause(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause.getClass().getSimpleName();
    }

    private static void log(String line) {
        System.out.println("[ProdSamples] " + line);
    }

    /** What one server's run counted, and what it found wrong. */
    private static final class Report {
        final String server;
        /** Per kind of file: loaded, rewritten, re-read. */
        final Map<String, int[]> kinds = new LinkedHashMap<>();
        final Map<String, Long> facts = new LinkedHashMap<>();
        final List<String> notes = new ArrayList<>();
        final List<String> problems = new ArrayList<>();

        Report(String server) {
            this.server = server;
        }

        void loaded(String kind) {
            kinds.computeIfAbsent(kind, k -> new int[3])[0]++;
        }

        void rewritten(String kind) {
            kinds.computeIfAbsent(kind, k -> new int[3])[1]++;
        }

        void reread(String kind) {
            kinds.computeIfAbsent(kind, k -> new int[3])[2]++;
        }

        void fact(String name, long add) {
            facts.merge(name, add, Long::sum);
        }

        void note(String line) {
            notes.add(line);
        }

        void problem(String path, String what) {
            problems.add(path + ": " + what);
        }

        void print() {
            for (Map.Entry<String, int[]> kind : kinds.entrySet()) {
                int[] n = kind.getValue();
                log(server + ": " + kind.getKey() + " files loaded=" + n[0] + " rewritten=" + n[1] + " re-read=" + n[2]);
            }
            for (Map.Entry<String, Long> fact : facts.entrySet()) {
                log(server + ": " + fact.getKey() + (fact.getValue() == 0 && fact.getKey().startsWith("data root")
                        ? "" : " = " + fact.getValue()));
            }
            for (String note : notes) {
                log(server + ": " + note);
            }
            log(server + ": problems = " + problems.size());
        }
    }

    /** The package-private parts of the race code that the loaders reach, which MockBukkit can't run whole. */
    private static final class Internals {
        private static final Method READ_LOCATION;
        private static final Method WITHOUT_PLACING;
        private static final Method LOAD_MARKER;
        private static final Method MARKER_BLOCKS;
        private static final Field START;
        private static final Field FINISH;

        static {
            try {
                READ_LOCATION = CheckpointManager.class.getDeclaredMethod("readLocation", JSONObject.class, String.class);
                WITHOUT_PLACING = Checkpoint.class.getDeclaredMethod("withoutPlacing", Location.class, String.class,
                        String.class);
                LOAD_MARKER = Checkpoint.class.getDeclaredMethod("loadMarkerFromFile");
                MARKER_BLOCKS = Checkpoint.class.getDeclaredMethod("markerBlockCount");
                START = CheckpointManager.class.getDeclaredField("start");
                FINISH = CheckpointManager.class.getDeclaredField("finish");
                for (java.lang.reflect.AccessibleObject member : new java.lang.reflect.AccessibleObject[] {READ_LOCATION,
                        WITHOUT_PLACING, LOAD_MARKER, MARKER_BLOCKS, START, FINISH}) {
                    member.setAccessible(true);
                }
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        static Location readLocation(JSONObject checkpoint) {
            return (Location) call(READ_LOCATION, null, checkpoint, "location");
        }

        static Checkpoint withoutPlacing(Location location, String name, String marker) {
            return (Checkpoint) call(WITHOUT_PLACING, null, location, name, marker);
        }

        static boolean loadMarker(Checkpoint checkpoint) {
            return (Boolean) call(LOAD_MARKER, checkpoint);
        }

        static int markerBlocks(Checkpoint checkpoint) {
            return (Integer) call(MARKER_BLOCKS, checkpoint);
        }

        static void setStart(CheckpointManager manager, Checkpoint checkpoint) throws IllegalAccessException {
            START.set(manager, checkpoint);
        }

        static void setFinish(CheckpointManager manager, Checkpoint checkpoint) throws IllegalAccessException {
            FINISH.set(manager, checkpoint);
        }

        private static Object call(Method method, Object target, Object... args) {
            try {
                return method.invoke(target, args);
            } catch (InvocationTargetException e) {
                Throwable cause = e.getCause();
                if (cause instanceof RuntimeException runtime) {
                    throw runtime;
                }
                if (cause instanceof Error error) {
                    throw error;
                }
                throw new IllegalStateException(cause);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
