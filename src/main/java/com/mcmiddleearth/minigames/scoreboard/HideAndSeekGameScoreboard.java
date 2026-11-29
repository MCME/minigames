/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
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

/**
 *
 * @author Eriol_Eandur
 */
public class HideAndSeekGameScoreboard extends GameScoreboard {
    
    private final Objective hidingObjective;
    private final Objective seekingObjective;
    
    private final Score hidingTimeScore;
    private final Score seekingTimeScore;
    private final Score hiddenPlayerScore;
    private final Score locatedPlayerScore;
    
    private final static String title = "Seeker: ";
    private final static String playerCountTitle = "Next Seeker: ";
    
    /** The countdown: it runs in the game's lifecycle, so it stops when the game ends. */
    private BukkitTask timerTask;

    private BossBar bar;
    
    public HideAndSeekGameScoreboard() {
        super(playerCountTitle+"?");
        hidingObjective = scoreboard.registerNewObjective("HidingTime", Criteria.DUMMY, Component.text(title+"?"));
        hidingTimeScore = hidingObjective.getScore(entry("hiding time remaining: ", NamedTextColor.YELLOW));
        
        seekingObjective = scoreboard.registerNewObjective("SeekingTime", Criteria.DUMMY, Component.text(title+"?"));
        seekingTimeScore = seekingObjective.getScore(entry("seeking time remaining: ", NamedTextColor.YELLOW));
        hiddenPlayerScore = seekingObjective.getScore(entry("hidden Players: ", NamedTextColor.RED));
        locatedPlayerScore = seekingObjective.getScore(entry("located Players: ", NamedTextColor.GREEN));
    }
    
    /** A score's entry name: Bukkit's scoreboard takes a § string for it (R31). */
    private static String entry(String text, NamedTextColor color) {
        return LegacyText.toSection(Component.text(text, color));
    }

    public void startHiding(String seeker, int hidingTime,BossBar bar, AbstractGame game) {
        this.bar = bar;
        hidingObjective.displayName(Component.text(title+seeker));
        seekingObjective.displayName(Component.text(title+seeker));
        hidingTimeScore.setScore(hidingTime);
        hidingObjective.setDisplaySlot(DisplaySlot.SIDEBAR);
        double progress = 1.0 / hidingTime;
        if(timerTask!=null) {
            timerTask.cancel();
        }
        timerTask = game.runRepeating(() -> {
            hidingTimeScore.setScore(hidingTimeScore.getScore()-1);
            if(hidingTimeScore.getScore()<1) {
                bar.setProgress(1.0);
                timerTask.cancel();
            }else{
                bar.setProgress(bar.getProgress()-progress);
            }
        }, 20, 20);
    }
    
    public void startSeeking(int seekingTime,BossBar bar, AbstractGame game) {
        this.bar = bar;
        seekingTimeScore.setScore(seekingTime);
        hiddenPlayerScore.setScore(getPlayerCount()-1);
        locatedPlayerScore.setScore(0);
        seekingObjective.setDisplaySlot(DisplaySlot.SIDEBAR);
        double progress = 1.0 / seekingTime;
        if(timerTask!=null) {
            timerTask.cancel();
        }
        timerTask = game.runRepeating(() -> {
            seekingTimeScore.setScore(seekingTimeScore.getScore()-1);
            if(seekingTimeScore.getScore()<1) {
                bar.setProgress(1.0);
                timerTask.cancel();
            }else{
                bar.setProgress(bar.getProgress()-progress);
            }
        }, 20, 20);
    }
    
    public void stop() {
        setSeeker("?");
        getPlayerCountObjective().setDisplaySlot(DisplaySlot.SIDEBAR);
        if(timerTask!=null) {
            timerTask.cancel();
        }
        timerTask = null;
    }
    
    public void locatePlayer() {
        hiddenPlayerScore.setScore(hiddenPlayerScore.getScore()-1);
        locatedPlayerScore.setScore(locatedPlayerScore.getScore()+1);
    }

    public void setSeeker(String name) {
        hidingObjective.displayName(Component.text(title+name));
        seekingObjective.displayName(Component.text(title+name));
        getPlayerCountObjective().displayName(Component.text(playerCountTitle+name));
    }
    


    @Override
    public void cancelTimers() {
        if(timerTask!=null) {
            timerTask.cancel();
        }
    }
}
