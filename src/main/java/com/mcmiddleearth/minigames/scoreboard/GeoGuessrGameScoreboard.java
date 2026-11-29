package com.mcmiddleearth.minigames.scoreboard;

import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.text.LegacyText;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.boss.BossBar;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;

import java.util.ArrayList;
import java.util.List;

/**
 *
 * @author Jubo
 */

public class GeoGuessrGameScoreboard extends GameScoreboard{

    private final Objective geoObjective, timerObjective;

    private final Score answerTimeScore, unfinishedScore;

    private int roundCount = 5;

    private int currentRound = 0;

    private final List<String> players = new ArrayList<>();

    /** The countdown: it runs in the game's lifecycle, so it stops when the game ends. */
    private BukkitTask timerTask;

    public GeoGuessrGameScoreboard() {
        super("GeoGuessr");
        geoObjective = scoreboard.registerNewObjective("geo", Criteria.DUMMY, Component.text("geo"));
        timerObjective = scoreboard.registerNewObjective("timer", Criteria.DUMMY, Component.text("timer"));
        setRoundDisplay();
        timerObjective.setDisplaySlot(DisplaySlot.SIDEBAR);
        // Score entries are plain strings; the colour codes are 2.6.3's, written through the legacy bridge (R31).
        answerTimeScore = timerObjective.getScore(entry(" time remaining: ", NamedTextColor.YELLOW));
        answerTimeScore.setScore(0);
        unfinishedScore = timerObjective.getScore(entry(" players thinking: ", NamedTextColor.RED));
        unfinishedScore.setScore(0);
    }

    private static String entry(String text, NamedTextColor color) {
        return LegacyText.toSection(Component.text(text, color));
    }

    public void startRound(int time, int players, BossBar bar, AbstractGame game){
        answerTimeScore.setScore(time);
        unfinishedScore.setScore(players);
        setRoundDisplay();
        bar.setTitle(LegacyText.toSection(Component.text("GeoGuessr: Round "+(currentRound+1), NamedTextColor.YELLOW)));
        double progress = 1.0 / time;
        if(timerTask!=null){
            timerTask.cancel();
        }
        timerObjective.setDisplaySlot(DisplaySlot.SIDEBAR);
        timerTask = game.runRepeating(() -> {
            answerTimeScore.setScore(answerTimeScore.getScore()-1);
            if(answerTimeScore.getScore()<1) {
                geoObjective.setDisplaySlot(DisplaySlot.SIDEBAR);
                bar.setProgress(1.0);
                timerTask.cancel();
            }else{
                bar.setProgress(bar.getProgress()-progress);
            }
        }, 20, 20);
    }

    public void addPlayer(String player){
        if(players.isEmpty()){
            geoObjective.setDisplaySlot(DisplaySlot.SIDEBAR);
        }
        Score score = geoObjective.getScore(player);
        players.add(player);
        score.setScore(0);
    }

    public void score(String player,int points){
        Score score = geoObjective.getScore(player);
        score.setScore(score.getScore()+points);
    }

    public void firstScore(String player,int points){
        Score score = geoObjective.getScore(player);
        score.setScore(score.getScore()+points);
    }

    public int getScore(String playerName) {
        return geoObjective.getScore(playerName).getScore();
    }

    private void setRoundDisplay(){
        geoObjective.displayName(Component.text("Round "+currentRound+" / " + roundCount));
        timerObjective.displayName(Component.text("Round "+currentRound+" / "+ roundCount));
    }

    public void addRound() {
        currentRound++;
        setRoundDisplay();
    }

    public void setRoundCount(int roundCount){
        this.roundCount = roundCount;
        setRoundDisplay();
    }

    public void stopRound(){
        if(timerTask!=null){
            timerTask.cancel();
        }
        geoObjective.setDisplaySlot(DisplaySlot.SIDEBAR);
    }
    public void playerFinished(){
        unfinishedScore.setScore(unfinishedScore.getScore()-1);
    }

    public void restart(){
        currentRound = 0;
        for(String name: players){
            geoObjective.getScore(name).setScore(0);
        }
        setRoundDisplay();
    }

    @Override
    public void cancelTimers() {
        if(timerTask!=null) {
            timerTask.cancel();
        }
    }
}
