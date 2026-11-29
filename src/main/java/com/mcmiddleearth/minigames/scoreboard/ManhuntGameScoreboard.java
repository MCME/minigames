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
 * Manhunt's sidebar: the player count between rounds, then the hiding countdown, then the seeking countdown with the
 * hidden and located counts. The countdowns drain the boss bar too.
 *
 * @author Jubo
 */
public class ManhuntGameScoreboard extends GameScoreboard{

    private final Objective hidingObjective;
    private final Objective seekingObjective;

    private final Score hidingTimeScore;
    private final Score seekingTimeScore;
    private final Score hiddenPlayerScore;
    private final Score locatedPlayerScore;

    private static final String TITLE = "Game running";
    private static final String PLAYER_COUNT_TITLE = "Game starting";

    /** The countdown: it runs in the game's lifecycle, so it stops when the game ends. */
    private BukkitTask timerTask;

    public ManhuntGameScoreboard(){
        super(PLAYER_COUNT_TITLE);
        hidingObjective = scoreboard.registerNewObjective("HidingTime", Criteria.DUMMY, Component.text(TITLE));
        hidingTimeScore = hidingObjective.getScore(entry("hiding time remaining: ", NamedTextColor.YELLOW));

        seekingObjective = scoreboard.registerNewObjective("SeekingTime", Criteria.DUMMY, Component.text(TITLE));
        seekingTimeScore = seekingObjective.getScore(entry("seeking time remaining: ", NamedTextColor.YELLOW));
        hiddenPlayerScore = seekingObjective.getScore(entry("hidden Players: ", NamedTextColor.RED));
        locatedPlayerScore = seekingObjective.getScore(entry("located Players: ", NamedTextColor.GREEN));
    }

    /** A score's entry name: Bukkit's scoreboard takes a § string for it (R31). */
    private static String entry(String text, NamedTextColor color) {
        return LegacyText.toSection(Component.text(text, color));
    }

    public void startHiding(int hidingTime, BossBar bar, AbstractGame game) {
        hidingObjective.displayName(Component.text(TITLE));
        seekingObjective.displayName(Component.text(TITLE));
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

    public void startSeeking(int seekingTime, BossBar bar, int seekerCount, AbstractGame game) {
        seekingTimeScore.setScore(seekingTime);
        hiddenPlayerScore.setScore(getPlayerCount()-seekerCount);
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
        getPlayerCountObjective().setDisplaySlot(DisplaySlot.SIDEBAR);
        if(timerTask!=null) {
            timerTask.cancel();
        }
        timerTask = null;
        // 2.6.3's debug titles, kept (games.md §3.5): the two objectives are off the sidebar from here on
        hidingObjective.displayName(Component.text("Test"));
        seekingObjective.displayName(Component.text("Test2"));
        getPlayerCountObjective().displayName(Component.text("Game finished"));
    }

    public void locatePlayer() {
        hiddenPlayerScore.setScore(hiddenPlayerScore.getScore()-1);
        locatedPlayerScore.setScore(locatedPlayerScore.getScore()+1);
    }

    @Override
    public void cancelTimers() {
        if(timerTask!=null) {
            timerTask.cancel();
        }
    }
}
