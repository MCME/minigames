package com.mcmiddleearth.minigames.scoreboard;

import net.kyori.adventure.text.Component;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;

import java.util.ArrayList;
import java.util.List;

/**
 * Werewolf's sidebar: the players with the suggestions against them, and during a vote the player up for it with
 * the yay and nay counts. The entries are the players' names and "yay: " and "nay: ", as in 2.6.3.
 *
 * @author Jubo
 */
public class WerewolfGameScoreboard extends GameScoreboard{

    private final Objective voteObjective;
    private final Objective suggestObjective;

    private final List<String> players = new ArrayList<>();

    private final Score yayScore;
    private final Score nayScore;

    private final static String voteTitle = "To be eliminated: ";

    public WerewolfGameScoreboard(){
        super("Game starting");
        voteObjective = scoreboard.registerNewObjective("Suggest", Criteria.DUMMY, Component.text("Suggest"));
        nayScore = voteObjective.getScore("nay: ");
        yayScore = voteObjective.getScore("yay: ");

        suggestObjective = scoreboard.registerNewObjective("Game starting", Criteria.DUMMY,
                Component.text("Game starting"));
        suggestObjective.setDisplaySlot(DisplaySlot.SIDEBAR);
    }
    public void start(){
        suggestObjective.displayName(Component.text("Game running"));
        suggestObjective.setDisplaySlot(DisplaySlot.SIDEBAR);
    }

    /** Puts the player on the sidebar with no suggestions. A player put on again (a revive) is listed once. */
    public void addPlayer(String player){
        if(players.isEmpty()){
            suggestObjective.setDisplaySlot(DisplaySlot.SIDEBAR);
        }
        Score score = suggestObjective.getScore(player);
        if(!players.contains(player)) {
            players.add(player);
        }
        score.setScore(0);
    }

    public void suggest(String player){
        Score score = suggestObjective.getScore(player);
        score.setScore(score.getScore()+1);
    }

    public void vote(boolean bool){
        if(bool){
            yayScore.setScore(yayScore.getScore()+1);
        }else{
            nayScore.setScore(nayScore.getScore()+1);
        }

    }

    public void putUpForVote(String player){
        voteObjective.displayName(Component.text(voteTitle+player));
        yayScore.setScore(0);
        nayScore.setScore(0);
        voteObjective.setDisplaySlot(DisplaySlot.SIDEBAR);
    }

    public void reset(){
        for(String p : players){
            Score score = suggestObjective.getScore(p);
            score.setScore(0);
        }
        suggestObjective.displayName(Component.text(voteTitle+"?"));
        suggestObjective.setDisplaySlot(DisplaySlot.SIDEBAR);
    }
}
