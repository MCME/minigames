package com.mcmiddleearth.minigames.quizQuestion;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.Permissions;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.game.QuizGame;
import com.mcmiddleearth.minigames.input.DialogResponse;
import com.mcmiddleearth.minigames.input.DialogView;
import com.mcmiddleearth.minigames.input.DialogView.FormField;
import com.mcmiddleearth.minigames.input.Forms;
import com.mcmiddleearth.minigames.input.TextAnswers;
import com.mcmiddleearth.minigames.text.Messages;
import com.mcmiddleearth.pluginutil.PlayerUtil;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

/**
 * Creating, submitting and editing a quiz question, each through one form (spec §5.2) in place of 2.6.3's chat
 * conversation of six to ten steps (input-and-data.md §1.4, §1.5).
 * <p>
 * The form holds the question, the type's own fields (four choices and the correct letters, the answer, or the number
 * and its tolerance) and the category letters, in 2.6.3's order. The field rules and the error texts are 2.6.3's:
 * <ul>
 * <li>every text is trimmed and its runs of spaces collapsed, as the chat client did before it sent a line; an empty
 * box is refused, because chat never sent an empty line;</li>
 * <li>single choice: exactly one letter A to D, any case; multiple choice: one or more, spaces allowed between them;</li>
 * <li>number and tolerance: whole numbers ({@code Integer.parseInt}), a negative tolerance allowed. A leading zero is
 * now plain decimal ({@code 010} is 10): 2.6.3 stored it as octal, a quirk of the Conversation API, as for answers;</li>
 * <li>categories: every character the first letter of a line of {@code questionCategories.dat}, case-sensitive.</li>
 * </ul>
 * Two rules are new. No changed field may be longer than 256 characters once normalised (R35 a): the box holds 256,
 * but a modified client can send more. And no field may hold a {@code ;} (R34): {@code questionTable.dat} is
 * {@code ;}-separated with no escaping, so 2.6.3 accepted the {@code ;} and {@code acceptquestions} later split the
 * line. Both are checked before the field's own rule.
 * The first error in field order is shown on the form again, with the values entered. A Cancel button replaces
 * {@code !cancel}. The edit form opens with the question's values, so {@code !keep} goes away: a field still holding
 * what it opened with keeps the stored value exactly as it was, unchecked, as {@code !keep} did. Values may now contain
 * the words {@code !cancel} and {@code !keep}.
 */
public final class QuestionForms {

    /** One of the two: the question read from the form, or the error line to show the form again with. */
    public record ParsedQuestion(AbstractQuestion question, String error) {

        public ParsedQuestion {
            if ((question == null) == (error == null)) {
                throw new IllegalArgumentException("A parsed question holds exactly one of question and error");
            }
        }

        static ParsedQuestion of(AbstractQuestion question) {
            return new ParsedQuestion(question, null);
        }

        static ParsedQuestion error(String error) {
            return new ParsedQuestion(null, error);
        }
    }

    static final String QUESTION = "question";
    static final String ANSWER = "answer";
    static final String PRECISION = "precision";
    static final String CORRECT = "correct";
    static final String CATEGORIES = "categories";
    private static final String[] CHOICES = {"choice_a", "choice_b", "choice_c", "choice_d"};

    private static final int BOX = FormField.MAX_TEXT;

    // 2.6.3's failure texts (the Enter* prompts), without "in chat"
    private static final String BAD_SINGLE = "[Invalid input] You did not type in a single answer letter.";
    private static final String BAD_MULTI = "[Invalid input] You did not type in possible answer letters.";
    private static final String BAD_NUMBER = "[Invalid input] You did not type in a whole number.";
    private static final String BAD_PRECISION = "Invalid input. Enter a whole number.";
    private static final String BAD_CATEGORIES
            = "[Invalid input] Type in the letters of the question categories, for example: 'abet'";
    // an empty box: chat could never send one, so these are new
    private static final String NO_QUESTION = "[Invalid input] You did not type in the question.";
    private static final String NO_ANSWER = "[Invalid input] You did not type in an answer.";
    // R34: the question table's separator
    private static final String SEMICOLON = "[Invalid input] A question can't contain a ';'.";
    // R35 (a): the box's limit, which a modified client can get past
    private static final String TOO_LONG = "[Invalid input] A field can't be longer than " + BOX + " characters.";

    private static final String SUBMITTED_DESCRIPTION = "Submitted quiz questions.";

    private final MiniGamesPlugin plugin;

    public QuestionForms(MiniGamesPlugin plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------------------------------- the form

    /** The form for a new question of {@code type}, or for editing {@code existingOrNull}, which must be of that type. */
    public DialogView.Form formFor(QuestionType type, AbstractQuestion existingOrNull) {
        if (existingOrNull != null && existingOrNull.getType() != type) {
            throw new IllegalArgumentException("The question is " + existingOrNull.getType() + ", not " + type);
        }
        List<FormField> fields = new ArrayList<>();
        for (Map.Entry<String, String> shown : shownValues(type, existingOrNull).entrySet()) {
            fields.add(new FormField(shown.getKey(), label(type, shown.getKey()), shown.getValue(), BOX,
                    isNumber(type, shown.getKey()) ? FormField.Kind.NUMBER : FormField.Kind.TEXT));
        }
        String title = (existingOrNull == null ? "New " : "Edit ") + typeName(type);
        return new DialogView.Form(title, body(type), fields, null, (int) Forms.LIFETIME.toSeconds());
    }

    /** The fields of the type in 2.6.3's prompt order, each with the text its box opens with (cut to the box). */
    private static Map<String, String> shownValues(QuestionType type, AbstractQuestion q) {
        Map<String, String> shown = new LinkedHashMap<>();
        shown.put(QUESTION, q == null ? "" : q.getQuestion());
        switch (type) {
            case FREE -> shown.put(ANSWER, q == null ? "" : ((FreeQuestion) q).getAnswer());
            case NUMBER -> {
                shown.put(ANSWER, q == null ? "" : String.valueOf(((NumberQuestion) q).getAnswer()));
                shown.put(PRECISION, q == null ? "" : String.valueOf(((NumberQuestion) q).getPrecision()));
            }
            case SINGLE, MULTI -> {
                for (int i = 0; i < CHOICES.length; i++) {
                    shown.put(CHOICES[i], q == null ? "" : choice((ChoiceQuestion) q, i));
                }
                shown.put(CORRECT, q == null ? "" : q.getCorrectAnswer());
            }
        }
        shown.put(CATEGORIES, q == null ? "" : q.getCategories());
        shown.replaceAll((key, value) -> fit(value));
        return shown;
    }

    private static String choice(ChoiceQuestion q, int index) {
        String[] answers = q.getAnswers();
        return answers != null && index < answers.length && answers[index] != null ? answers[index] : "";
    }

    private static String fit(String value) {
        if (value == null) {
            return "";
        }
        return value.length() > BOX ? value.substring(0, BOX) : value;
    }

    private static boolean isNumber(QuestionType type, String key) {
        return type == QuestionType.NUMBER && (ANSWER.equals(key) || PRECISION.equals(key));
    }

    private static String label(QuestionType type, String key) {
        return switch (key) {
            case QUESTION -> "Question";
            case ANSWER -> type == QuestionType.NUMBER ? "Answer (a whole number)" : "Answer";
            case PRECISION -> "Tolerance for an answer to be called correct";
            case CORRECT -> type == QuestionType.SINGLE ? "Letter of the correct answer" : "Letters of the correct answers";
            case CATEGORIES -> "Category letters";
            default -> "Choice " + Character.toUpperCase(key.charAt(key.length() - 1));
        };
    }

    /** The type as the question details name it. */
    private static String typeName(QuestionType type) {
        return switch (type) {
            case FREE -> "FREE answer question";
            case NUMBER -> "NUMBER answer question";
            case SINGLE -> "SINGLE choice question";
            case MULTI -> "MULTI choice question";
        };
    }

    /** 2.6.3's hints and its list of categories, which it showed before asking for the letters. */
    private static String body(QuestionType type) {
        StringBuilder body = new StringBuilder();
        if (type == QuestionType.SINGLE) {
            body.append("Only one answer is correct.\n");
        } else if (type == QuestionType.MULTI) {
            body.append("More than one answer may be correct.\n");
        }
        body.append("Categories for quiz questions:");
        for (String category : PluginData.getQuestionCategories()) {
            body.append('\n').append(category);
        }
        body.append("\nType in the letters of the categories this question will be in.");
        return body.toString();
    }

    // ------------------------------------------------------------------------------------------- reading

    /** Reads a new question of {@code type} from the form's values. */
    public ParsedQuestion parse(QuestionType type, DialogResponse r) {
        return read(type, r, null);
    }

    /**
     * Reads the edit of {@code existing}: a field that still holds what the form opened with keeps the stored value as
     * it was, unchecked, as 2.6.3's {@code !keep} did; any other is read as for a new question. {@code existing}
     * itself is not changed.
     */
    public ParsedQuestion parseEdit(AbstractQuestion existing, DialogResponse r) {
        return read(existing.getType(), r, existing);
    }

    private ParsedQuestion read(QuestionType type, DialogResponse r, AbstractQuestion old) {
        Fields in = new Fields(r, old == null ? null : shownValues(type, old));
        String question = in.text(QUESTION, old == null ? null : old.getQuestion(), NO_QUESTION);
        if (in.error != null) {
            return ParsedQuestion.error(in.error);
        }
        AbstractQuestion result;
        switch (type) {
            case FREE -> {
                String answer = in.text(ANSWER, old == null ? null : ((FreeQuestion) old).getAnswer(), NO_ANSWER);
                String categories = categories(in, old);
                if (in.error != null) {
                    return ParsedQuestion.error(in.error);
                }
                result = new FreeQuestion(question, answer, categories);
            }
            case NUMBER -> {
                NumberQuestion n = (NumberQuestion) old;
                Integer answer = in.number(ANSWER, n == null ? null : n.getAnswer(), BAD_NUMBER);
                Integer precision = in.number(PRECISION, n == null ? null : n.getPrecision(), BAD_PRECISION);
                String categories = categories(in, old);
                if (in.error != null) {
                    return ParsedQuestion.error(in.error);
                }
                result = new NumberQuestion(question, answer, precision, categories);
            }
            default -> {
                ChoiceQuestion c = (ChoiceQuestion) old;
                String[] choices = new String[CHOICES.length];
                for (int i = 0; i < CHOICES.length; i++) {
                    char letter = ChoiceQuestion.getAnswerCharacter(i);
                    choices[i] = in.text(CHOICES[i], c == null ? null : choice(c, i),
                            "[Invalid input] You did not type in choice " + letter + ".");
                }
                String correct = in.letters(type == QuestionType.SINGLE, c == null ? null : c.getCorrectAnswer());
                String categories = categories(in, old);
                if (in.error != null) {
                    return ParsedQuestion.error(in.error);
                }
                result = type == QuestionType.SINGLE
                        ? new SingleChoiceQuestion(question, choices, correct, categories)
                        : new ChoiceQuestion(question, choices, correct, categories);
            }
        }
        return ParsedQuestion.of(result);
    }

    private static String categories(Fields in, AbstractQuestion old) {
        return in.checked(CATEGORIES, old == null ? null : old.getCategories(),
                value -> !value.isEmpty() && PluginData.areValidCategories(value), BAD_CATEGORIES);
    }

    /** The values of one response. The first error in field order is kept; later fields are still read. */
    private static final class Fields {
        private final DialogResponse r;
        /** For an edit: what each box opened with. */
        private final Map<String, String> shown;
        String error;

        Fields(DialogResponse r, Map<String, String> shown) {
            this.r = r;
            this.shown = shown;
        }

        private String raw(String key) {
            String value = r.values().get(key);
            return value == null ? "" : value;
        }

        /** True when an edit's box still holds what it opened with: the stored value is kept. */
        private boolean kept(String key) {
            return shown != null && shown.get(key).equals(raw(key));
        }

        private void fail(String text) {
            if (error == null) {
                error = text;
            }
        }

        String text(String key, String stored, String empty) {
            return checked(key, stored, value -> !value.isEmpty(), empty);
        }

        String checked(String key, String stored, java.util.function.Predicate<String> valid, String invalid) {
            if (kept(key)) {
                return stored;
            }
            String value = TextAnswers.normalise(raw(key));
            if (value.length() > BOX) {
                fail(TOO_LONG);
            } else if (value.contains(";")) {
                fail(SEMICOLON);
            } else if (!valid.test(value)) {
                fail(invalid);
            }
            return value;
        }

        Integer number(String key, Integer stored, String invalid) {
            if (kept(key)) {
                return stored;
            }
            String value = TextAnswers.normalise(raw(key));
            if (value.length() > BOX) {
                fail(TOO_LONG);
                return 0;
            }
            if (value.contains(";")) {
                fail(SEMICOLON);
                return 0;
            }
            try {
                return Integer.parseInt(value);
            } catch (NumberFormatException e) {
                fail(invalid);
                return 0;
            }
        }

        String letters(boolean single, String stored) {
            return checked(CORRECT, stored, value -> single
                            ? value.length() == 1 && ChoiceQuestion.isLetterValid(value.charAt(0))
                            : !value.isEmpty() && ChoiceQuestion.isAnswerValid(value),
                    single ? BAD_SINGLE : BAD_MULTI);
        }
    }

    // ------------------------------------------------------------------------------------------- the three flows

    /**
     * {@code /game question <type> [pos]}: a new question for the manager's quiz, put at {@code index} (0-based), or
     * at the end for -1 or a position that no longer exists. Nothing goes to disk until savequiz or acceptquestions.
     */
    public void create(Player p, QuizGame game, QuestionType type, int index) {
        plugin.forms().show(p, formFor(type, null), (who, r) -> {
            if (!mayManage(who, game)) {
                return null;
            }
            ParsedQuestion parsed = parse(type, r);
            if (parsed.error() != null) {
                return parsed.error();
            }
            game.addQuestion(parsed.question(), index >= 0 && index <= game.countQuestions() ? index : -1);
            messages().sendInfo(who, "You added a new question to the quiz.");
            return null;
        }, who -> messages().sendInfo(who, "You cancelled creating a new Question."));
    }

    /**
     * {@code /game submitquestion [type]}: a question for the plugin's submit quiz (R21). {@code submitted.json} is
     * written as one document holding every submission since the last review (R27), and the question joins the submit
     * quiz only once that write worked, so memory and disk agree.
     */
    public void submit(Player p, QuestionType type) {
        plugin.forms().show(p, formFor(type, null), (who, r) -> {
            if (!who.hasPermission(Permissions.USER)) {
                noPermission(who);
                return null;
            }
            ParsedQuestion parsed = parse(type, r);
            if (parsed.error() != null) {
                return parsed.error();
            }
            if (PluginData.submissionsReadOnly()) {
                // R35 (c): an unreadable submitted.json that could not be moved aside is never overwritten
                return "There was an error. Nothing was saved.";
            }
            QuizGame submissions = plugin.submissions();
            List<AbstractQuestion> all = new ArrayList<>(submissions.getQuestions());
            all.add(parsed.question());
            try {
                QuizGame.saveQuestionsToJson(PluginData.getSubmittedQuestionsFile(), SUBMITTED_DESCRIPTION, all);
            } catch (IOException | RuntimeException e) {
                plugin.getLogger().log(Level.SEVERE, "Could not save a submitted question.", e);
                return "There was an error. Nothing was saved.";
            }
            submissions.addQuestion(parsed.question(), -1);
            messages().sendInfo(who, "You submitted a new question.");
            return null;
        }, who -> messages().sendInfo(who, "You cancelled creating a new Question."));
    }

    /**
     * {@code /game question edit <#>}: changes {@code question} in place, so its table line and answered state stay.
     * The form holds the question itself: if it was removed from the quiz meanwhile, nothing is saved (2.6.3 held its
     * number and wrote into whatever question had moved there).
     */
    public void edit(Player p, QuizGame game, AbstractQuestion question) {
        plugin.forms().show(p, formFor(question.getType(), question), (who, r) -> {
            if (!mayManage(who, game)) {
                return null;
            }
            if (game.getQuestions().stream().noneMatch(q -> q == question)) {
                messages().sendError(who, "That question is no longer in the quiz. Nothing was saved.");
                return null;
            }
            ParsedQuestion parsed = parseEdit(question, r);
            if (parsed.error() != null) {
                return parsed.error();
            }
            copy(parsed.question(), question);
            messages().sendInfo(who, "Changes saved.");
            return null;
        }, who -> messages().sendInfo(who, "You cancelled editing."));
    }

    private static void copy(AbstractQuestion from, AbstractQuestion to) {
        to.setQuestion(from.getQuestion());
        to.setCategories(from.getCategories());
        switch (to) {
            case FreeQuestion free -> free.setAnswer(((FreeQuestion) from).getAnswer());
            case NumberQuestion number -> {
                number.setAnswer(((NumberQuestion) from).getAnswer());
                number.setPrecision(((NumberQuestion) from).getPrecision());
            }
            case ChoiceQuestion choice -> {
                choice.setAnswers(((ChoiceQuestion) from).getAnswers());
                choice.setCorrectAnswers(from.getCorrectAnswer());
            }
            default -> throw new IllegalStateException("Unknown question class " + to.getClass().getName());
        }
    }

    /** The manager's permissions, and the game still running with this player as its manager (re-read at Save). */
    private boolean mayManage(Player who, QuizGame game) {
        if (!who.hasPermission(Permissions.USER) || !who.hasPermission(Permissions.MANAGER)) {
            noPermission(who);
            return false;
        }
        if (game.hasEnded() || !plugin.games().all().contains(game)) {
            messages().sendError(who, "That game has ended. Nothing was saved.");
            return false;
        }
        if (!PlayerUtil.isSame(game.getManager(), who)) {
            messages().sendError(who, "You are not the manager of this game.");
            return false;
        }
        return true;
    }

    private void noPermission(Player who) {
        messages().sendError(who, "You don't have permission to run this command.");
    }

    private Messages messages() {
        return plugin.messages();
    }
}
