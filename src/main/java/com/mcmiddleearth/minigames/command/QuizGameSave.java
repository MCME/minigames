/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.data.FileNames;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.game.GameType;
import com.mcmiddleearth.minigames.game.QuizGame;
import java.io.File;
import java.util.Optional;
import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Eriol_Eandur
 */
public class QuizGameSave extends AbstractGameCommand {

    public QuizGameSave(String... permissionNodes) {
        super(2, true, permissionNodes);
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
            Optional<File> resolved = FileNames.resolve(PluginData.getQuestionDir(), args[0], "json");
            if(resolved.isEmpty()) {
                sendInvalidFileNameMessage(cs);
                return;
            }
            File file = resolved.get();
            String description = args[1];
            for(int i = 2; i < args.length;i++) {
                description = description + " "+ args[i];
            }
            String finalDescription = description;
            if(file.exists()) {
                confirm((Player) cs, "A question file with that name already exists. Overwrite it?",
                        () -> save((Player) cs, quizGame, file, finalDescription),
                        () -> sendAbordMessage((Player) cs));
            }
            else {
                save((Player) cs, quizGame, file, finalDescription);
            }
        }
    }
    
    private void save(Player player, QuizGame quizGame, File file, String description) {
        if (!MiniGamesPlugin.getPluginInstance().games().all().contains(quizGame)) {
            messages().sendError(player, "That game has ended. Nothing was saved.");
            return;
        }
        try {
            quizGame.saveQuestionsToJson(file, description);
            sendQuestionsSavedMessage(player);
        } catch (IOException ex) {
            sendIOErrorMessage(player);
            Logger.getLogger(QuizGameSave.class.getName()).log(Level.SEVERE, null, ex);
        }
    }
    
    private void sendIOErrorMessage(Player player) {
        messages().sendError(player, "There was an error. Nothing was saved.");
    }

    private void sendQuestionsSavedMessage(Player player) {
        messages().sendInfo(player, "Questions of the game were saved to disk.");
    }

    private void sendAbordMessage(Player player) {
        messages().sendInfo(player, "Saving questions cancelled.");
    }

}
