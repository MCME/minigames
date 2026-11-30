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
package com.mcmiddleearth.minigames.quizQuestion;

import com.mcmiddleearth.minigames.text.Messages;
import net.kyori.adventure.text.Component;

import java.util.List;

/**
 *
 * @author Eriol_Eandur
 */
public abstract class AbstractQuestion {
    
    private String question;
    private final QuestionType type;
    
    private String categories = "";
    
    private boolean answered = false;
    private int id = 0;
    
    public AbstractQuestion(String question, QuestionType type, String categories) {
        if(categories !=null) {
            this.categories = categories;
        }
        this.question = question;
        this.type = type;
    }
    
    public abstract boolean isCorrectAnswer(String answer);
    
    public abstract String getCorrectAnswer();
    
    public void setCategories(String categories) {
        if(categories!=null) {
            this.categories=categories;
        }
    }
    
    /**
     * The question's details, in 2.6.3's words and colours: what a manager who isn't playing gets when the question
     * is sent, and the hover of the question list. The lines hold the stored text as plain text, and MiniMessage
     * never sees it. The question list's hover wraps each line as {@code §} text and reads it back through
     * {@link com.mcmiddleearth.minigames.text.LegacyText} (R47), so a {@code §} code in stored text colours that
     * hover, as it did in 2.6.3.
     */
    public abstract List<Component> detailLines();

    /** "[Type] ..." and "[Question] ...", the first two detail lines of every type. */
    protected List<Component> typeAndQuestionLines(String typeText) {
        return List.of(
                Component.text().append(Component.text("[Type]", Messages.HIGHLIGHT))
                        .append(Component.text(" " + typeText, Messages.HIGHLIGHT_STRESSED)).build(),
                Component.text().append(Component.text("[Question] ", Messages.HIGHLIGHT))
                        .append(Component.text(getQuestion(), Messages.HIGHLIGHT_STRESSED)).build());
    }

    public String getQuestion() {
        return question;
    }

    public void setQuestion(String question) {
        this.question = question;
    }

    public QuestionType getType() {
        return type;
    }

    public String getCategories() {
        return categories;
    }

    public boolean isAnswered() {
        return answered;
    }

    public void setAnswered(boolean answered) {
        this.answered = answered;
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }
}
