package com.mcmiddleearth.minigames.data;

import com.mcmiddleearth.minigames.game.QuizGame;
import com.mcmiddleearth.minigames.quizQuestion.ChoiceQuestion;
import com.mcmiddleearth.minigames.quizQuestion.FreeQuestion;
import com.mcmiddleearth.minigames.quizQuestion.NumberQuestion;
import com.mcmiddleearth.minigames.quizQuestion.SingleChoiceQuestion;
import com.mcmiddleearth.minigames.testutil.LegacyReaders;
import com.mcmiddleearth.minigames.testutil.MiniGamesTest;
import org.bukkit.configuration.file.YamlConfiguration;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.File;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Spec section 6, the rollback path: what 3.0 writes reads the way 2.6.3 reads it. The 2.6.3 readers are in
 * {@link LegacyReaders}. (The race JSON half is in RaceJsonTest, which writes a race and reads it the 2.6.3 way.)
 */
class RollbackFormatTest extends MiniGamesTest {

    @Test
    void quizFileIsOneDocumentWith2_6_3Keys() throws Exception {
        PlayerMock manager = player("Mgr1");
        run(manager, "game create quiz q1");
        QuizGame game = (QuizGame) plugin.games().byName("q1").orElseThrow();
        game.addQuestion(new FreeQuestion("Free?", "Orcrist", "abc"), -1);
        game.addQuestion(new NumberQuestion("Number?", 50, 5, "abc"), -1);
        game.addQuestion(new SingleChoiceQuestion("Single?", new String[] {"A1", "B1", "C1", "D1"}, "B", "abc"), -1);
        game.addQuestion(new ChoiceQuestion("Multi?", new String[] {"A1", "B1", "C1", "D1"}, "AC", "abc"), -1);
        File file = new File(PluginData.getQuestionDir(), "mine.json");

        game.saveQuestionsToJson(file, "text");
        game.saveQuestionsToJson(file, "text");

        JSONObject doc = LegacyReaders.wholeFileDocument(file.toPath());
        assertEquals("text", doc.get("description"));
        JSONArray questions = (JSONArray) doc.get("questions");
        assertEquals(4, questions.size());
        JSONObject number = (JSONObject) questions.get(1);
        assertEquals(50L, number.get("Answer"), "2.6.3 casts number answers to Long");
        assertEquals(5L, number.get("Precision"));
        QuizGame other = new QuizGame(manager, "q2");
        other.loadQuestionsFromJson(file);
        assertEquals(4, other.countQuestions());
    }

    @Test
    void highscoreAndRaceTimeKeysAreThe2_6_3Ones() {
        UUID uuid = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        HighscoreStore store = plugin.highscores();

        store.setSeekWin(uuid);
        store.setHideWin(uuid);
        store.setGeoWin(uuid);
        store.setRaceWin(uuid);
        store.setQuizWin(uuid);
        store.setHuntWin(uuid);
        store.setManhuntHide(uuid);
        // racetime.yml, laid out as raceHighscoreAbstract writes it
        store.raceTimes().createSection("raceOne");
        store.raceTimes().getConfigurationSection("raceOne").createSection("PB");
        store.raceTimes().getConfigurationSection("raceOne").createSection("Best");
        store.raceTimes().getConfigurationSection("raceOne").getConfigurationSection("PB").set(uuid.toString(), 75);
        store.raceTimes().getConfigurationSection("raceOne").getConfigurationSection("Best").set("UUID", other.toString());
        store.raceTimes().getConfigurationSection("raceOne").getConfigurationSection("Best").set("Time", 61);
        store.saveRaceTimes();

        YamlConfiguration wins = LegacyReaders.yaml(new File(PluginData.getHighscoreDir(), "highscore.yml"));
        for (String path : new String[] {"hide.seek", "hide.hide", "geo", "race", "quiz", "manhunt.hunt",
                "manhunt.manhunthide"}) {
            assertEquals(1, LegacyReaders.wins(wins, path, uuid), path);
        }
        YamlConfiguration times = LegacyReaders.yaml(new File(PluginData.getHighscoreDir(), "racetime.yml"));
        assertEquals(75, LegacyReaders.racePersonalBest(times, "raceOne", uuid));
        assertEquals(other.toString(), LegacyReaders.raceBestHolder(times, "raceOne"));
        assertEquals(61, LegacyReaders.raceBestTime(times, "raceOne"));
    }
}
