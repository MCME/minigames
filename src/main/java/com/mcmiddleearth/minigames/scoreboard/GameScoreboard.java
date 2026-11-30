/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.scoreboard;

import com.mcmiddleearth.minigames.text.LegacyText;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;

/**
 *
 * @author Eriol_Eandur
 */
public class GameScoreboard {
  
    protected final Scoreboard scoreboard;
    
    private final Objective playerCountObjective;
    
    private final Score playerCountScore;

    public GameScoreboard(String name) {
        scoreboard = Bukkit.getServer().getScoreboardManager().getNewScoreboard();
        // R32: the Criteria overload, with the title as a component
        playerCountObjective = scoreboard.registerNewObjective("PlayerCount", Criteria.DUMMY, Component.text(name));
        // a score's entry name: Bukkit's scoreboard takes a § string for it (R31)
        playerCountScore = playerCountObjective.getScore(
                LegacyText.toSection(Component.text("players ", NamedTextColor.BLUE)));
        playerCountScore.setScore(0);
        playerCountObjective.setDisplaySlot(DisplaySlot.SIDEBAR);
    }
    
    public void incrementPlayer() {
        playerCountScore.setScore(playerCountScore.getScore()+1);
    }
    
    public void decrementPlayer() {
        playerCountScore.setScore(playerCountScore.getScore()-1);
    }
    
    protected int getPlayerCount() {
        return playerCountScore.getScore();
    }

    protected Objective getPlayerCountObjective() {
        return playerCountObjective;
    }

    public Scoreboard getScoreboard() {
        return scoreboard;
    }

    /** Cancels the repeating tasks this scoreboard started. Called when its game ends. */
    public void cancelTimers() {
    }
}
