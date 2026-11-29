/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.quizQuestion.QuestionType;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Eriol_Eandur
 */
public class QuizGameQuestionsSubmit extends AbstractGameCommand{
    
    public QuizGameQuestionsSubmit(String... permissionNodes) {
        super(0, true, permissionNodes);
        cmdGroup = CmdGroup.LORE_QUIZ;
        setShortDescription(": Submits a quiz question.");
        setUsageDescription(" single|multi|free|number: Initiates a conversation to create a new question of the specified type. Without a type a single choice question is created.");
    }
    
    /** Any player may submit; no game is needed. The question goes to the plugin's hidden submit quiz (R21). */
    @Override
    protected void execute(CommandSender cs, String... args) {
        QuestionType type = null;
        if(args.length>0) {
            type = QuestionType.getQuestionType(args[0]);
            if(type==null) {
                sendInvalidQuestionType(cs);
                return;
            }
        }
        if(type == null) {
            type = QuestionType.SINGLE;
        }
        MiniGamesPlugin.getPluginInstance().questionForms().submit((Player)cs, type);
    }
 
    private void sendInvalidQuestionType(CommandSender cs) {
        messages().sendError(cs, "You specified an invalid question type. Valid question types are: /game question [free|number|mulit|single]");
    }
 }
