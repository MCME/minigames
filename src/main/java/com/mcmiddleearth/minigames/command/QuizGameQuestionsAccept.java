/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.game.GameType;
import com.mcmiddleearth.minigames.game.QuizGame;
import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Eriol_Eandur
 */
public class QuizGameQuestionsAccept extends AbstractGameCommand {

    public QuizGameQuestionsAccept(String... permissionNodes) {
        super(0, true, permissionNodes);
        cmdGroup = CmdGroup.LORE_QUIZ;
        setShortDescription(": Saves questions to file.");
        setUsageDescription(" <filename> <description>: Saves all questions of the game to file <filename>. A <description> will be saved with the questions.");
    }
    
    @Override
    protected void execute(CommandSender cs, String... args) {
        AbstractGame game = getGame((Player) cs);
        if(game != null && isManager((Player) cs, game) 
                        && isCorrectGameType((Player) cs, game, GameType.LORE_QUIZ)) {
            QuizGame quizGame = (QuizGame) game;
            confirm((Player) cs, "Are you sure to add all questions of this quiz to the MCME question data table?",
                    () -> accept((Player) cs, quizGame),
                    () -> sendAbordMessage((Player) cs));
        }
    }
    
    private void accept(Player player, QuizGame quizGame) {
        if (!MiniGamesPlugin.getPluginInstance().games().all().contains(quizGame)) {
            messages().sendError(player, "That game has ended. Nothing was saved.");
            return;
        }
        // the yes re-reads who manages the quiz, as the question forms do: it may have been handed over meanwhile
        if (!isManager(player, quizGame)) {
            return;
        }
        // R35 (b): a ';' or a line break from 2.6.3-era files would split a table line, so nothing is accepted
        List<Integer> refused = quizGame.questionsTheTableCantHold();
        if (!refused.isEmpty()) {
            sendCantStoreMessage(player, refused);
            return;
        }
        try {
            quizGame.saveQuestionsToDataFile(PluginData.getQuestionDataTable());
            sendQuestionsSavedMessage(player);
        } catch (IOException ex) {
            sendIOErrorMessage(player);
            Logger.getLogger(QuizGameQuestionsAccept.class.getName()).log(Level.SEVERE, null, ex);
        }
    }
    
    private void sendCantStoreMessage(Player player, List<Integer> refused) {
        String numbers = refused.stream().map(String::valueOf).collect(Collectors.joining(", "));
        boolean one = refused.size() == 1;
        messages().sendError(player, (one ? "Question " : "Questions ") + numbers + (one ? " holds" : " hold")
                + " a ';' or a line break, which the question table can't store. Edit or remove "
                + (one ? "it" : "them") + ", then accept again. Nothing was saved.");
    }

    private void sendIOErrorMessage(Player player) {
        messages().sendError(player, "There was an error. Nothing was saved.");
    }

    private void sendQuestionsSavedMessage(Player player) {
        messages().sendInfo(player, "Questions of the quiz were accepted.");
    }

    private void sendAbordMessage(Player player) {
        messages().sendInfo(player, "Accepting questions cancelled.");
    }

}
