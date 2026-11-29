/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.command;

import com.mcmiddleearth.minigames.text.LegacyText;
import com.mcmiddleearth.minigames.text.Messages;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.Component;
import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.Permissions;
import com.mcmiddleearth.minigames.game.AbstractGame;
import com.mcmiddleearth.minigames.game.GameType;
import com.mcmiddleearth.minigames.game.QuizGame;
import com.mcmiddleearth.minigames.quizQuestion.AbstractQuestion;
import com.mcmiddleearth.minigames.quizQuestion.QuestionType;
import com.mcmiddleearth.pluginutil.NumericUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 *
 * @author Eriol_Eandur
 */
public class QuizGameQuestion extends AbstractGameCommand{
    
    public QuizGameQuestion(String... permissionNodes) {
        super(0, true, permissionNodes);
        cmdGroup = CmdGroup.LORE_QUIZ;
        setShortDescription(": Manipulates questions of a quiz game.");
        setUsageDescription(" <questionType>|<manage> [#ID]: Arguments <questionType> may be 'single', 'multi', 'free' or 'number' and will initiate a conversation to create a new question, which will be added to the quiz. Argument <manage> may be 'remove', 'list', 'edit', 'submit', 'review' ,'accept', 'clear' or 'load'. See manual for full description.");
    }
    
    @Override
    protected void execute(CommandSender cs, String... args) {
        if(args.length>0) {
            String[] rest = java.util.Arrays.copyOfRange(args, 1, args.length);
            if(args[0].equalsIgnoreCase("submit")) {
                dispatch(cs, "submitquestion", rest);
                return;
            }else if(args[0].equalsIgnoreCase("review")) {
                dispatch(cs, "reviewquestions", rest);
                return;
            }else if(args[0].equalsIgnoreCase("accept")) {
                dispatch(cs, "acceptquestions", rest);
                return;
            }else if(args[0].equalsIgnoreCase("load")) {
                dispatch(cs, "loadquestions", rest);
                return;
            }else if(args[0].equalsIgnoreCase("clear")) {
                dispatch(cs, "clear", rest);
                return;
            }
        }
        if(!((Player)cs).hasPermission(Permissions.MANAGER)) {
            sendNoPermsErrorMessage(cs);
            return;
        }
        AbstractGame game = getGame((Player) cs);
        if(game != null && isManager((Player) cs, game) 
                        && isCorrectGameType((Player) cs, game, GameType.LORE_QUIZ)) {
            QuizGame quizGame = (QuizGame) game;
            int questionIndex = -1;
            if(args.length>1) {
                try {
                    questionIndex = Integer.parseInt(args[1])-1;
                    if(questionIndex <0 || questionIndex >= quizGame.getQuestions().size()) {
                        questionIndex=-1;
                    }
                }
                catch(NumberFormatException e) {
                    questionIndex = -1;
                }
            }
            QuestionType type = null;
            if(args.length>0) {
                if(args[0].equalsIgnoreCase("remove")) {
                    if(quizGame.isAnnounced()) {
                        sendAlreadyAnnouncedErrorMessage(cs);
                        return;
                    }
                    if(questionIndex==-1) {
                        sendInvalidIdMessage(cs);
                        return;
                    }
                    quizGame.removeQuestion(questionIndex);
                    sendQuestionRemovedMessage(cs);
                    return;
                }
                else if(args[0].equalsIgnoreCase("edit")) {
                    if(questionIndex==-1) {
                        sendInvalidIdMessage(cs);
                        return;
                    }
                    // The form holds the question itself, not its number, so a remove meanwhile can't redirect it.
                    MiniGamesPlugin.getPluginInstance().questionForms()
                            .edit((Player)cs, quizGame, quizGame.getQuestions().get(questionIndex));
                    return;
                }
                else if (args[0].equalsIgnoreCase("list")) {
                    int page = 1;
                    if(args.length>1 && NumericUtil.isInt(args[1])){
                        page = NumericUtil.getInt(args[1]);
                    }
                    sendListQuestionsMessage(cs, quizGame, page);
                    return;
                }
                else {    
                    type = QuestionType.getQuestionType(args[0]);
                    if(type==null) {
                        sendInvalidQuestionType(cs);
                        return;
                    }
                }
            }
            if(type == null) {
                type = QuestionType.SINGLE;
            }
            // 2.6.3 refused while the manager was in a conversation. A form replaces any MiniGames dialog the client
            // may have dropped, and other plugins' chat conversations no longer clash with it.
            MiniGamesPlugin.getPluginInstance().questionForms().create((Player)cs, quizGame, type, questionIndex);
        }
    }
 
    private void sendInvalidQuestionType(CommandSender cs) {
        messages().sendError(cs, "You specified an invalid question type. Valid question types are: /game question [free|number|mulit|single]");
    }

    private void sendInvalidIdMessage(CommandSender cs) {
        messages().sendError(cs, "You have to specify a valid question id");
    }

    private void sendQuestionRemovedMessage(CommandSender cs) {
        messages().sendInfo(cs, "Question removed.");
    }

    private void sendListQuestionsMessage(CommandSender cs, QuizGame quizGame, int page) {
        if(quizGame.getQuestions().isEmpty()) {
            messages().sendInfo(cs, "No Questions in this game.");
            return;
        }
        Component header = messages().infoLine(Component.text("Questions in this game. "));
        List<Component> list = new ArrayList<>();
        int id = 1;
        for(AbstractQuestion question : quizGame.getQuestions()) {
            String questionText = question.getQuestion();
            List<Component> detailText = question.detailLines();
            Component number = messages().withHover(messages().clickable(Component.text().color(NamedTextColor.DARK_GREEN)
                        .append(Component.text(""+id))
                        .append(Component.text(" ["+(question.getId()==0?"-":question.getId())+"]"+": ", NamedTextColor.AQUA))
                        .build(), "/game question edit "+id), hoverFormat(detailText));
            list.add(Component.text().color(NamedTextColor.WHITE).append(number)
                        .append(messages().clickable(Component.text(questionText.replace("\\n", "\n")), "/game question edit "+id)).build());
            id++;
        }
        messages().sendList(cs, header, list, "/game question list", page);
    }

    /**
     * 2.6.3's hover of the question list: each detail line wrapped at 70 characters, the first line uncoloured and
     * every later one in the stressed highlight colour, the details' own colours on top. The lines are wrapped as
     * {@code §} text, as 2.6.3's were, and turned back into components through {@link LegacyText}.
     */
    private Component hoverFormat(List<Component> details) {
        List<String> hoverMessage = new ArrayList<>();
        for(Component detail : details) {
            hoverMessage.add(LegacyText.toSection(detail));
        }
        class MyScanner {
            private final Scanner scanner;
            public String currentToken=null;
            public MyScanner(String string) {
                scanner = new Scanner(string);
                scanner.useDelimiter(" ");
                if(scanner.hasNext()) {
                    currentToken = scanner.next();
                }
            }
            public String next() {
                if(scanner.hasNext()) {
                    currentToken = scanner.next();
                } else {
                    currentToken = null;
                }
                return currentToken;
            }
            public boolean hasCurrent() {
                return currentToken != null;
            }
            public boolean hasNext() {
                return scanner.hasNext();
            }
        }
        int LENGTH_OF_LINE = 70;
        TextComponent.Builder result = Component.text();
        boolean firstLine = true;
        for(String str:hoverMessage) {
            MyScanner scanner = new MyScanner(str);
            while (scanner.hasCurrent()) {
                String line = scanner.currentToken+" ";
                scanner.next();
                while(scanner.hasCurrent() && line.length()+scanner.currentToken.length()<LENGTH_OF_LINE) {
                    line = line.concat(scanner.currentToken+" ");
                    scanner.next();
                }
                // 2.6.3 started the first line uncoloured and every later line in the stressed highlight colour.
                Component drawn = LegacyText.fromSection(line + "\n");
                result.append(firstLine ? drawn : drawn.colorIfAbsent(Messages.HIGHLIGHT_STRESSED));
                firstLine = false;
            }
        }
        return result.build();
    }
    

 }
