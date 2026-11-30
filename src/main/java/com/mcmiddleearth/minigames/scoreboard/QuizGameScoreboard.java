/*
 * Copyright (C) 2015 MCME
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package com.mcmiddleearth.minigames.scoreboard;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.text.LegacyText;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.boss.BossBar;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;

/**
 *
 * @author Eriol_Eandur
 */
public class QuizGameScoreboard extends GameScoreboard{
    
    private final Objective quizObjective, timerObjective;
    
    private final Score answerTimeScore, unfinishedScore;
    
    private int questionCount = 0;
    
    private int currentQuestion = 0;
    
    private final List<String> players = new ArrayList<>();

    private BukkitRunnable timerTask;
    
    public QuizGameScoreboard() {
        super("Quiz");
        quizObjective = scoreboard.registerNewObjective("quiz", Criteria.DUMMY, Component.text("quiz"));
        timerObjective = scoreboard.registerNewObjective("timer", Criteria.DUMMY, Component.text("timer"));
        setQuestionDisplay();
        timerObjective.setDisplaySlot(DisplaySlot.SIDEBAR);
        // Score entries are plain strings; the colour codes are 2.6.3's, written through the legacy bridge.
        answerTimeScore = timerObjective.getScore(LegacyText.toSection(Component.text(" time remaining: ", NamedTextColor.YELLOW)));
        answerTimeScore.setScore(0);
        unfinishedScore = timerObjective.getScore(LegacyText.toSection(Component.text(" players thinking: ", NamedTextColor.RED)));
        unfinishedScore.setScore(0);
    }
    
    public void startQuestion(int time, int players, BossBar bar) {
        answerTimeScore.setScore(time);
        unfinishedScore.setScore(players);
        currentQuestion++;
        setQuestionDisplay();
        bar.setTitle(LegacyText.toSection(Component.text("Quiz: Question "+currentQuestion, NamedTextColor.YELLOW)));
        double progress = 1.0 / time;
        if(timerTask!=null) {
            timerTask.cancel();
        }
        timerObjective.setDisplaySlot(DisplaySlot.SIDEBAR);
        timerTask = new BukkitRunnable() {
            @Override
            public void run() {
                answerTimeScore.setScore(answerTimeScore.getScore()-1);
                if(answerTimeScore.getScore()<1) {
                    quizObjective.setDisplaySlot(DisplaySlot.SIDEBAR);
                    bar.setProgress(1.0);
                    cancel();
                }else{
                    bar.setProgress(bar.getProgress()-progress);
                }
            }};
        timerTask.runTaskTimer(MiniGamesPlugin.getPluginInstance(), 20, 20);
    }
    
    public void stopQuestion() {
        if(timerTask!=null) {
            timerTask.cancel();
        }
        quizObjective.setDisplaySlot(DisplaySlot.SIDEBAR);
    }
    
    public void addPlayer(String playerName) {
        if(players.isEmpty()) {
            quizObjective.setDisplaySlot(DisplaySlot.SIDEBAR);
        }
        Score score = quizObjective.getScore(playerName);
        players.add(playerName);
        score.setScore(0);
    }
    
    public void score(String playerName) {
        Score score = quizObjective.getScore(playerName);
        score.setScore(score.getScore()+1);
    }
    
    public int getScore(String playerName) {
        return quizObjective.getScore(playerName).getScore();
    }
    
    public void addQuestion() {
        questionCount++;
        setQuestionDisplay();
    }
    
    public void removeQuestion() {
        questionCount--;
        if(currentQuestion>questionCount) {
            currentQuestion = questionCount;
        }
        setQuestionDisplay();
    }
    
    public void restart() {
        currentQuestion = 0;
        for(String name: players) {
            quizObjective.getScore(name).setScore(0);
        }
        setQuestionDisplay();
    }
    
    private void setQuestionDisplay() {
        quizObjective.displayName(Component.text("Question "+currentQuestion+" / " + questionCount));
        timerObjective.displayName(Component.text("Question "+currentQuestion+" / " + questionCount));
    }

    public void clearQuestions() {
        questionCount  = 0;
        restart();
    }

    public void playerFinished() {
        unfinishedScore.setScore(unfinishedScore.getScore()-1);
    }


    @Override
    public void cancelTimers() {
        if(timerTask!=null) {
            timerTask.cancel();
        }
    }
}
