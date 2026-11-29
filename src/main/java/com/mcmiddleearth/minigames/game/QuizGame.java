/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.game;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.Permissions;
import com.mcmiddleearth.minigames.data.AtomicFiles;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.data.QuizJson;
import com.mcmiddleearth.minigames.input.ChatButtons;
import com.mcmiddleearth.minigames.input.DialogResponse;
import com.mcmiddleearth.minigames.input.DialogTracker;
import com.mcmiddleearth.minigames.input.DialogView;
import com.mcmiddleearth.minigames.input.TextAnswers;
import com.mcmiddleearth.minigames.quizQuestion.*;
import com.mcmiddleearth.minigames.scoreboard.QuizGameScoreboard;
import com.mcmiddleearth.minigames.text.LegacyText;
import com.mcmiddleearth.minigames.text.Messages;
import com.mcmiddleearth.pluginutil.NumericUtil;
import com.mcmiddleearth.pluginutil.PlayerUtil;
import com.mcmiddleearth.pluginutil.StringUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.util.Ticks;
import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.OfflinePlayer;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.ParseException;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.function.DoubleSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import static com.mcmiddleearth.minigames.data.PluginData.getGame;


/**
 * A lore quiz. Each question is a dialog per player (spec §5.2): buttons for a single choice, toggles for a multiple
 * choice, a text box for a free or a number answer. The texts of the results are 2.6.3's, sent only to the player
 * who answered.
 * <p>
 * The time limit is fixed per question ({@code answerTime}, default 30 s): a wrong-format answer brings the dialog
 * back with an error line and does not buy more time. Each player also gets an [Answer] button in chat that opens the
 * question again while it is theirs to answer (after Escape, a teleport, or another dialog on top). A player who has a
 * MiniGames form open when the question arrives gets only that button. Leaving, a kick, a quit, the end of the game
 * and {@code /game clear} cancel the question as 2.6.3 did ("Question cancelled."), and close only our own dialog.
 *
 * @author Eriol_Eandur
 */
public class QuizGame extends AbstractGame {

    private static final String DIALOG_TITLE = "Lore Quiz";
    private static final String SHOW_FAILED = "The question couldn't be shown. Click [Answer] in chat to try again.";
    private static final Title.Times TITLE_TIMES
            = Title.Times.times(Ticks.duration(20), Ticks.duration(80), Ticks.duration(20));

    private final List<AbstractQuestion> questions = new ArrayList<>();
    
    private boolean randomQuestions = true;
    private boolean randomChoices = true;

    private boolean started = false;
    
    private int nextQuestion = 0;

    private int answerTime = 30; //seconds
    
    /** Every player who has the question that is out still to answer, by UUID (fix 1.14), in the order it was sent. */
    private final Map<UUID, Asked> playersInQuestion = new LinkedHashMap<>();

    /** The question that is out: a new object per send, so an old timer can never end a later question. */
    private Object round;
    private int roundSeconds;
    private long roundDeadline;
    private BukkitTask roundTimer;

    /** Where the per-player shuffle of the choices draws from; tests feed it. */
    private DoubleSupplier choiceRandom = Math::random;

    /** The plugin this game runs in. Callbacks use it, never the static instance, which is null after a disable. */
    private final MiniGamesPlugin plugin = MiniGamesPlugin.getPluginInstance();

    private BossBar bar;

    public QuizGame(Player manager, String name) {
        super(manager, name, GameType.LORE_QUIZ, new QuizGameScoreboard());
        setGm3Allowed(true);
        setCollision(true);
        setGlow(false);
        setFlightAllowed(true);
        setTeleportAllowed(true);
        setWarpAllowed(true);

        BossBar bar = getBossBar();
        bar.setTitle(LegacyText.toSection(Component.text("Quiz", NamedTextColor.YELLOW)));
        bar.setProgress(1.0);
        bar.setVisible(true);
        this.bar = bar;
    }

    /** One player's part in the question that is out. It is also the owner of that player's question dialog. */
    private static final class Asked {
        final UUID player;
        final AbstractQuestion question;
        /** For a choice question: the choices in this player's order, each led by its original letter, as 2.6.3. */
        final String[] choices;

        Asked(UUID player, AbstractQuestion question, String[] choices) {
            this.player = player;
            this.question = question;
            this.choices = choices;
        }
    }

    /** What a player answered: the answer in the question's own terms, and the echo they see; or why it's no answer. */
    private record Typed(String answer, String echo, String error, String raw) {

        static Typed of(String answer, String echo) {
            return new Typed(answer, echo, null, null);
        }

        static Typed invalid(String error, String raw) {
            return new Typed(null, null, error, raw);
        }
    }

    @Override
    public void addPlayer(Player player) {
        super.addPlayer(player);
        board().addPlayer(player.getName());
        bar.addPlayer(player);
    }
    
    @Override
    public void playerMove(PlayerMoveEvent event) {
        //overrides limited game area in AbstractGame
    }
   
    @Override
    public String getGameChatTag(Player player) {
        if(player.getUniqueId().equals(UUID.fromString("b8d1ce5c-2b38-428c-9bb8-c8ee6ad58c4b")))
            return LegacyText.toSection(Component.text("<Game Master ", NamedTextColor.DARK_RED));
        if(PlayerUtil.isSame(getManager(), player)) {
            return LegacyText.toSection(Component.text("<Host ", NamedTextColor.DARK_AQUA));
        }
        else {
            return super.getGameChatTag(player);
        }
    }
    
    public int countQuestions() {
        return questions.size();
    }
    
    public void setRandom(boolean question, boolean choice) {
        if(this.randomQuestions && !question) {
            nextQuestion = 0;
        }
        this.randomQuestions = question;
        this.randomChoices = choice;
    }
    
    public void addQuestion(AbstractQuestion question, int index) {
        if(index==-1) {
            questions.add(question);
        }
        else {
            questions.add(index, question);
            if(nextQuestion>=index) {
                nextQuestion++;
            }
        }
        board().addQuestion();
    }
    
    public void removeQuestion(int index) {
        questions.remove(index);
        board().removeQuestion();
    }
    
    public void resetQuestions() {
        nextQuestion = 0;
        for(AbstractQuestion search: questions) {
            search.setAnswered(false);
        }
        board().restart();
    }
    
    public boolean hasNextQuestion() {
        for(AbstractQuestion search: questions) {
            if(!search.isAnswered()){
                return true;
            }
        }
        return false;
    }
    
    public AbstractQuestion getNextQuestion() {
        if(hasNextQuestion()) {
            if(randomQuestions) {
                int questionsLeft = 0;
                for(AbstractQuestion search: questions) {
                    if(!search.isAnswered()){
                        questionsLeft++;
                    }
                }
                int rand = (int) Math.round(Math.floor(questionsLeft*Math.random()));
                nextQuestion = 0;
                while(questions.get(nextQuestion).isAnswered()) {
                    nextQuestion++;
                }
                for(int i=0; i<rand; i++) {
                    nextQuestion++;
                    while(questions.get(nextQuestion).isAnswered()) {
                        nextQuestion++;
                    }
                }
            }
            return questions.get(nextQuestion);
        }
        else { 
            return null;
        }
    }
    
    public void setAnswerTime(int answerTime) {
        if(answerTime > 0) {
            this.answerTime = answerTime;
        }
    }
    
    /** Tests: the shuffle of the choices draws from here instead of Math.random. */
    void shuffleChoicesWith(DoubleSupplier random) {
        this.choiceRandom = random;
    }

    /**
     * Sends the next question to every online player of the game (not to spectators, nor to a manager who isn't
     * playing; that manager gets the details in chat, as in 2.6.3). Does nothing while a question is still out, so two
     * quick {@code /game send} can't overlap.
     */
    public void sendQuestion() {
        if(hasEnded() || isPlayerInQuestion() || !hasNextQuestion()) {
            return;
        }
        started = true;
        AbstractQuestion question = getNextQuestion();
        nextQuestion++;
        question.setAnswered(true);
        bar.setProgress(1.0);
        board().startQuestion(answerTime, this.countOnlinePlayer(),bar);
        if(roundTimer != null) {
            roundTimer.cancel();
        }
        Object thisRound = new Object();
        round = thisRound;
        roundSeconds = answerTime;
        roundDeadline = Bukkit.getCurrentTick() + answerTime * 20L;
        roundTimer = lifecycle().later(() -> timeUp(thisRound), answerTime * 20L);
        List<Player> online = getOnlinePlayers();
        for (Player player : online) {
            playersInQuestion.put(player.getUniqueId(), new Asked(player.getUniqueId(), question, orderFor(question)));
        }
        DialogTracker tracker = plugin.dialogTracker();
        for (Player player : online) {
            Asked asked = playersInQuestion.get(player.getUniqueId());
            if(asked == null) {
                continue;
            }
            // Busy rule (spec §5.2): a player with one of our forms open gets only the [Answer] button.
            boolean busy = tracker.hasOurForm(player.getUniqueId());
            // 2.6.3's Effect.CLICK1, which paper-api 26.2 deprecates as an alias of DISPENSER_FAIL (level event 1001)
            player.playEffect(player.getLocation(), Effect.DISPENSER_FAIL,0);
            Component button = answerButton(asked);
            player.sendMessage(questionLine(asked, button));
            // R41: an answer typed in public chat out of habit is held back, and the player is told where to answer
            plugin.chatGuard().guard(asked.player, asked, messages().errorLine(Component.text()
                    .append(Component.text("Your message wasn't sent: use ")).append(button)
                    .append(Component.text(" to answer.")).build()));
            if(!busy) {
                showQuestion(player, asked, null, "");
            }
        }
        if(getManager() != null && !isInGame(this.getManager())) {
            Player onlineManager = Bukkit.getPlayer(this.getManager().getUniqueId());
            if(onlineManager!=null) {
                for(Component line : question.detailLines()) {
                    onlineManager.sendMessage(line);
                }
            }
        }
    }

    /**
     * The dialog for the player: the choices as buttons (single) or toggles (multi) in the player's own order, or a
     * text box for a free or a number answer.
     */
    public DialogView viewFor(Player p, AbstractQuestion q) {
        Asked asked = playersInQuestion.get(p.getUniqueId());
        if(asked == null || asked.question != q) {
            return view(new Asked(p.getUniqueId(), q, orderFor(q)), null, "", answerTime);
        }
        return view(asked, null, "", secondsLeft());
    }

    /** The player's answer from their question dialog. Anything that isn't theirs to answer is ignored. */
    public void answer(Player p, DialogResponse r) {
        Asked asked = playersInQuestion.get(p.getUniqueId());
        if(asked != null) {
            answer(p, asked, r);
        }
    }

    private void answer(Player p, Asked asked, DialogResponse r) {
        if(!stillAsked(p, asked)) {
            return;
        }
        if(!p.hasPermission(Permissions.USER)) {
            messages().sendError(p, "You don't have permission to run this command.");
            return;
        }
        if(r.cancelled()) {
            return;     // Escape or Cancel is no answer yet: the [Answer] button opens the question again
        }
        Typed typed = read(asked, r);
        if(typed == null) {
            return;
        }
        if(typed.error() != null) {
            showQuestion(p, asked, typed.error(), typed.raw());
            return;
        }
        // 2.6.3's local echo: a chat line only this player sees. Nothing about an answer goes anywhere else.
        p.sendMessage(Component.text("[Your Answer] " + typed.echo(), NamedTextColor.BLUE));
        sendResult(p, asked, typed.answer());
        finish(asked);
    }

    /** True while the player is online, in this game, and this part of the question is still theirs to answer. */
    private boolean stillAsked(Player p, Asked asked) {
        return plugin.isEnabled() && !hasEnded() && p.isOnline() && isInGame(p.getUniqueId())
                && playersInQuestion.get(p.getUniqueId()) == asked;
    }

    private String[] orderFor(AbstractQuestion question) {
        if(!(question instanceof ChoiceQuestion choice)) {
            return null;
        }
        return randomChoices ? choice.getInRandomOrder(choiceRandom) : choice.getInProperOrder();
    }

    private boolean isSingleChoice(AbstractQuestion question) {
        return question.getType() == QuestionType.SINGLE;
    }

    /** The [Answer] button that opens the player's question again. The chat-guard notice reuses it. */
    private Component answerButton(Asked asked) {
        return ChatButtons.button(plugin, "Answer", Duration.ofSeconds(roundSeconds),
                ChatButtons.UNLIMITED_USES, clicker -> reopen(clicker, asked));
    }

    /** "[Question] <question> [Answer]": the question in 2.6.3's colours, and the button that opens it again. */
    private Component questionLine(Asked asked, Component button) {
        return Component.text()
                .append(Component.text("[Question] ", NamedTextColor.YELLOW))
                .append(Component.text(asked.question.getQuestion(), NamedTextColor.GOLD))
                .append(Component.text(" "))
                .append(button)
                .build();
    }

    private void reopen(Player clicker, Asked asked) {
        if(!stillAsked(clicker, asked)) {
            return;
        }
        if(!clicker.hasPermission(Permissions.USER)) {
            messages().sendError(clicker, "You don't have permission to run this command.");
            return;
        }
        showQuestion(clicker, asked, null, "");
    }

    private void showQuestion(Player p, Asked asked, String error, String initial) {
        UUID id = asked.player;
        plugin.dialogTracker().show(p, asked, view(asked, error, initial, secondsLeft()), SHOW_FAILED, response -> {
            Player now = Bukkit.getPlayer(id);
            if(now != null) {
                answer(now, asked, response);
            }
        });
    }

    private DialogView view(Asked asked, String error, String initial, int seconds) {
        AbstractQuestion question = asked.question;
        String time = seconds + (seconds == 1 ? " second to answer" : " seconds to answer");
        if(asked.choices != null) {
            List<String> labels = new ArrayList<>();
            for(int i = 0; i < asked.choices.length; i++) {
                labels.add("[" + ChoiceQuestion.getAnswerCharacter(i) + "] " + asked.choices[i].substring(1));
            }
            boolean multi = !isSingleChoice(question);
            String body = question.getQuestion() + (multi ? "\nMore than one answer may be correct." : "") + "\n" + time;
            return new DialogView.Choice(DIALOG_TITLE, body, labels, multi, seconds, error);
        }
        String hint = question instanceof NumberQuestion ? "Your answer (a whole number)" : "Your answer";
        return new DialogView.Text(DIALOG_TITLE, question.getQuestion() + "\n" + time, hint, initial, error, seconds);
    }

    /** Whole seconds left of the question that is out, rounded up, at least 1. */
    private int secondsLeft() {
        long ticks = roundDeadline - Bukkit.getCurrentTick();
        return (int) Math.max(1, (ticks + 19) / 20);
    }

    /**
     * Reads a response. A choice maps the player's letters back to the original ones through their shuffle, as
     * 2.6.3's prompts did. A typed answer is trimmed and its spaces collapsed first, as the chat client did before
     * (Review Focus 3). Returns null for a response that is no answer at all.
     */
    private Typed read(Asked asked, DialogResponse r) {
        if(asked.choices != null) {
            StringBuilder original = new StringBuilder();
            StringBuilder shown = new StringBuilder();
            if(isSingleChoice(asked.question)) {
                int index;
                try {
                    index = Integer.parseInt(r.button());
                } catch(NumberFormatException e) {
                    return null;
                }
                if(index < 0 || index >= asked.choices.length) {
                    return null;
                }
                original.append(asked.choices[index].charAt(0));
                shown.append(ChoiceQuestion.getAnswerCharacter(index));
            } else {
                for(int i = 0; i < asked.choices.length; i++) {
                    if("true".equals(r.values().get("option_" + i))) {
                        original.append(asked.choices[i].charAt(0));
                        shown.append(ChoiceQuestion.getAnswerCharacter(i));
                    }
                }
                if(original.isEmpty()) {
                    return Typed.invalid("[Invalid input] You did not choose an answer.", "");
                }
            }
            return Typed.of(original.toString(), shown.toString());
        }
        String raw = r.values().getOrDefault("answer", "");
        String typed = TextAnswers.normalise(raw);
        if(asked.question instanceof NumberQuestion) {
            // A plain decimal whole number (spec §5.2): "010" is 10. 2.6.3's Conversation API read it as octal.
            try {
                Integer.parseInt(typed);
            } catch(NumberFormatException e) {
                return Typed.invalid("[Invalid input] You did not type in a whole number.", raw);
            }
            return Typed.of(typed, typed);
        }
        if(typed.isEmpty()) {
            return Typed.invalid("[Invalid input] You did not type in an answer.", raw);
        }
        return Typed.of(typed, typed);
    }

    /** 2.6.3's result lines (AskQuestionConversationFactory, graceful exit). */
    private void sendResult(Player p, Asked asked, String answer) {
        AbstractQuestion question = asked.question;
        if(question.isCorrectAnswer(answer)) {
            incrementScore(p);
            if(question instanceof NumberQuestion number && Integer.parseInt(answer) != number.getAnswer()) {
                messages().sendInfo(p, "Almost! The right answer was "+question.getCorrectAnswer()
                        +" but you were close enough.");
            } else {
                messages().sendInfo(p, "You answered this Question correctly.");
            }
        } else if(question instanceof NumberQuestion number) {
            messages().sendInfo(p, "You failed to answer this Question correctly. Correct answer was "
                    +question.getCorrectAnswer()+". Allowed deviation from correct answer was "+number.getPrecision()+".");
        } else {
            messages().sendInfo(p, "You failed to answer this Question correctly. Correct answer: "
                    +correctAnswerFor(asked));
        }
    }

    /** 2.6.3's timeout line, including its missing space before "Allowed" for numbers. */
    private void sendTimeUp(Player p, Asked asked) {
        if(asked.question instanceof NumberQuestion number) {
            messages().sendInfo(p, "Time to answer expired. Correct answer: "
                    +number.getCorrectAnswer()+"."+"Allowed deviation from correct answer was "+number.getPrecision()+".");
        } else {
            messages().sendInfo(p, "Time to answer expired. Correct answer: "+correctAnswerFor(asked));
        }
    }

    /**
     * The correct answer as the player saw it: for choices, each correct original letter (in A to D order) turned
     * into the letter it had in that player's order, as 2.6.3 did.
     */
    private String correctAnswerFor(Asked asked) {
        AbstractQuestion question = asked.question;
        if(asked.choices == null) {
            return question.getCorrectAnswer();
        }
        StringBuilder result = new StringBuilder();
        for(Character letter : ChoiceQuestion.parseAnswer(question.getCorrectAnswer())) {
            for(int i = 0; i < asked.choices.length; i++) {
                if(asked.choices[i].charAt(0) == letter) {
                    result.append(ChoiceQuestion.getAnswerCharacter(i));
                    break;
                }
            }
        }
        return result.toString();
    }

    /** The time limit of the round is up: everyone still answering gets 2.6.3's timeout line. */
    private void timeUp(Object thisRound) {
        if(thisRound != round) {
            return;
        }
        roundTimer = null;
        for(Asked asked : new ArrayList<>(playersInQuestion.values())) {
            if(playersInQuestion.get(asked.player) != asked) {
                continue;
            }
            Player p = Bukkit.getPlayer(asked.player);
            if(p != null) {
                plugin.dialogTracker().closeIfOurs(p, asked);
                sendTimeUp(p, asked);
            }
            finish(asked);
        }
    }

    /**
     * The player is done with the question. The last one to finish stops it, as in 2.6.3. If the tracker still holds
     * this question for the player (an answer through {@link #answer(Player, DialogResponse)} skips the tracker), the
     * entry goes too, or the busy rule would stay on for the next question (P49).
     */
    private void finish(Asked asked) {
        if(playersInQuestion.remove(asked.player, asked)) {
            plugin.chatGuard().release(asked.player, asked);
            DialogTracker tracker = plugin.dialogTracker();
            if(tracker.isOurs(asked.player, asked)) {
                tracker.cleared(asked.player);
            }
            board().playerFinished();
            if(playersInQuestion.isEmpty()) {
                stopQuestion();
            }
        }
    }

    /**
     * Leave, kick or quit: 2.6.3's "Question cancelled." for that player, and only our own dialog is closed. A player
     * who quits is not sent a close, only forgotten.
     */
    private void cancelQuestionOf(UUID player, boolean quitting) {
        Asked asked = playersInQuestion.get(player);
        if(asked == null) {
            return;
        }
        Player p = Bukkit.getPlayer(player);
        if(p != null) {
            DialogTracker tracker = plugin.dialogTracker();
            if(quitting) {
                if(tracker.isOurs(player, asked)) {
                    tracker.cleared(player);
                }
            } else {
                tracker.closeIfOurs(p, asked);
            }
            messages().sendInfo(p, "Question cancelled.");
        }
        finish(asked);
    }

    /**
     * Ends the question that is out: everyone still answering gets "Question cancelled." and their dialog (if ours)
     * closes; after the last question the winner is announced. 2.6.3 cancelled each player through the Conversation
     * API, and the last cancel stopped the question a second time inside this one, so {@code /game clear} on the
     * last question announced and wrote the quiz win twice. Here it happens once (fix 1.10).
     */
    public void stopQuestion() {
        closeQuestion();
        if(!hasNextQuestion()) {
            bar.setTitle(LegacyText.toSection(Component.text("Quiz", NamedTextColor.YELLOW)));
            if(!announceWinner(false)) {
                Player manager = onlineManager();
                if(manager!=null) {
                    sendManagerWinnerInfo(manager);
                }
            }
        }
    }

    /**
     * Closes the question that is out without settling it: its timer stops, and everyone still answering gets
     * "Question cancelled." and their dialog (if ours) closes. No winner is announced.
     */
    private void closeQuestion() {
        board().stopQuestion();
        if(roundTimer != null) {
            roundTimer.cancel();
            roundTimer = null;
        }
        round = null;
        DialogTracker tracker = plugin.dialogTracker();
        for(Asked asked : new ArrayList<>(playersInQuestion.values())) {
            Player p = Bukkit.getPlayer(asked.player);
            if(p != null) {
                tracker.closeIfOurs(p, asked);
                messages().sendInfo(p, "Question cancelled.");
            }
            playersInQuestion.remove(asked.player);
            plugin.chatGuard().release(asked.player, asked);
            board().playerFinished();
        }
        bar.setProgress(1.0);
    }
    
    public boolean announceWinner(boolean allowEqual) {
        int maxScore = 0;
        List<Player> winner = new ArrayList<>();
        boolean equalMaxScore = true;
        for(Player player: getOnlinePlayers()) {
            int score = board().getScore(player.getName());
            if(score>maxScore) {
                maxScore = score;
                winner.clear();
                winner.add(player);
                equalMaxScore = false;
            }
            else if(score == maxScore) {
                equalMaxScore = true;
                winner.add(player);
            }
        }
        if(winner.size()>0 && (allowEqual || winner.size()==1)) {
            String winnerNames = winner.get(0).getName();
            for(int i=1;i<winner.size()-1;i++) {
                winnerNames = winnerNames + ", "+winner.get(i).getName();
            }
            if(winner.size()>1) {
                winnerNames = winnerNames + " and "+winner.get(winner.size()-1).getName();
            }
            Title congrats = Title.title(Component.text("Congrats", NamedTextColor.GOLD),
                    Component.text("You won the quiz game."), TITLE_TIMES);
            Title gameOver = Title.title(Component.text("Game Over", NamedTextColor.BLUE),
                    Component.text(winnerNames+" won the quiz."), TITLE_TIMES);
            List<UUID> winners = new ArrayList<>();
            for(Player player: winner) {
                getWinHighscore().setQuizWin(player.getUniqueId());
                player.showTitle(congrats);
                winners.add(player.getUniqueId());
            }
            for(Player player : getOnlinePlayers()) {
                if(!winners.contains(player.getUniqueId())) {
                    player.showTitle(gameOver);
                }
            }
            Player manager = onlineManager();
            if(manager!=null && !PluginData.isInGame(manager)) {
                manager.showTitle(gameOver);
            }
            return true;
        }
        return false;
    }

    public boolean isPlayerInQuestion() {
        return !playersInQuestion.isEmpty();
    }
    
    @Override
    public void end(Player sender) {
        if(hasEnded()) return;
        // As in 2.6.3, a /game end cancels everyone's question, and on the last question that announces the winner. A
        // server stop or the manager going offline closes the question without a result, as in the other games (R45's
        // rule, R35 n): only a /game end, or the quiz running out of questions, decides the quiz.
        if(isPlayerInQuestion()) {
            if(endReason() == EndReason.COMMAND) {
                stopQuestion();
            } else {
                closeQuestion();
            }
        }
        for(Player player : getOnlinePlayers()){
            bar.removePlayer(player);
        }
        super.end(sender);
    }
    
    @Override
    public void removePlayer(OfflinePlayer player) {
        super.removePlayer(player);
        Player onlinePlayer = Bukkit.getPlayer(player.getUniqueId()); 
        if(onlinePlayer!=null) {
            bar.removePlayer(onlinePlayer);
        }
        cancelQuestionOf(player.getUniqueId(), false);
    }
    
    /** A quit cancels the player's question, as Paper's quit abandoned their conversation in 2.6.3. */
    @Override
    public void playerLeaveServer(PlayerQuitEvent event) {
        super.playerLeaveServer(event);
        cancelQuestionOf(event.getPlayer().getUniqueId(), true);
    }
    
    public void incrementScore(Player player) {
        board().score(player.getName());
    }
    
    public void clearQuestions() {
        if(isPlayerInQuestion()) {
            stopQuestion();
        }
        questions.clear();
        board().clearQuestions();
        resetQuestions();
    }

    private QuizGameScoreboard board() {
        return (QuizGameScoreboard) getBoard();
    }

    private Messages messages() {
        return plugin.messages();
    }

    private Player onlineManager() {
        return getManager() == null ? null : Bukkit.getPlayer(getManager().getUniqueId());
    }
    
    public void saveQuestionsToJson(File file, String description) throws IOException {
        saveQuestionsToJson(file, description, questions);
    }
    
    public static void saveQuestionsToJson(File file, String description, List<AbstractQuestion> questions) 
                                     throws IOException {
        JSONArray jQuestionArray = new JSONArray();
        for (AbstractQuestion question : questions) {
            JSONObject jQuestion = new JSONObject();
            jQuestion.put("Question",question.getQuestion());
            jQuestion.put("Type", question.getType().getName());
            jQuestion.put("Categories", question.getCategories());
            switch(question.getType()) {
                case FREE:
                    jQuestion.put("Answer", ((FreeQuestion)question).getAnswer());
                    break;
                case NUMBER:
                    jQuestion.put("Answer", ((NumberQuestion)question).getAnswer());
                    jQuestion.put("Precision", ((NumberQuestion)question).getPrecision());
                    break;
                case SINGLE:
                case MULTI:
                    JSONArray jChoices = new JSONArray();
                    jChoices.addAll(Arrays.asList(((ChoiceQuestion)question).getAnswers()));
                    jQuestion.put("Choices", jChoices);
                    jQuestion.put("Correct", ((ChoiceQuestion)question).getCorrectAnswer());
            }
            jQuestionArray.add(jQuestion);
        }
        JSONObject jFile = new JSONObject();
        jFile.put("questions", jQuestionArray);
        jFile.put("description", description);
        // Written whole (fix 1.1). 2.6.3 opened the file in append mode, so every save stacked another document.
        AtomicFiles.writeString(file.toPath(), jFile.toJSONString());
    }
    
    public void loadQuestionsFromJson(File file) throws FileNotFoundException, ParseException{
        List<AbstractQuestion> newQuestions = new ArrayList<>();
        loadQuestionsFromJson(file, newQuestions);
        for(AbstractQuestion question : newQuestions) {
            addQuestion(question, -1);
        }
    }
    
    public static void loadQuestionsFromJson(File file, List<AbstractQuestion> questions) 
                                        throws FileNotFoundException, ParseException {
        try {
            // R27: submission files hold the union of all their documents; quiz save files the last one.
            JSONArray jQuestions = QuizJson.isSubmissionFile(file.getName())
                    ? QuizJson.readUnion(file.toPath(), MiniGamesPlugin.getPluginInstance().getLogger()).questions()
                    : (JSONArray) QuizJson.readLast(file.toPath(), MiniGamesPlugin.getPluginInstance().getLogger())
                            .get("questions");
            jsonToQuestions(jQuestions, questions);
        } catch (FileNotFoundException | ParseException ex) {
            //MiniGamesPlugin.getPluginInstance().getLogger().log(Level.SEVERE, null, ex);
            throw ex;
        } catch (IOException ex) {
            // Any other read problem answers as an invalid file, as an unreadable file did before.
            throw new FileNotFoundException(ex.getMessage());
        }
    }

    /**
     * Loads a submission file ({@code submitted.json}) into {@code questions}: the union of all its documents.
     * Returns true when the file ends in a cut-off document, so the caller can set the original aside.
     * Unlike the command's loader this lets every failure through, so nothing is ever overwritten after one.
     */
    public static boolean loadSubmissionFile(File file, List<AbstractQuestion> questions)
            throws IOException, ParseException {
        QuizJson.Union union = QuizJson.readUnion(file.toPath(), MiniGamesPlugin.getPluginInstance().getLogger());
        List<AbstractQuestion> read = new ArrayList<>();
        jsonToQuestions(union.questions(), read);
        questions.addAll(read);
        return union.incomplete();
    }

    public boolean loadSubmissionFile(File file) throws IOException, ParseException {
        List<AbstractQuestion> read = new ArrayList<>();
        boolean incomplete = loadSubmissionFile(file, read);
        for(AbstractQuestion question : read) {
            addQuestion(question, -1);
        }
        return incomplete;
    }

    private static void jsonToQuestions(JSONArray jQuestions, List<AbstractQuestion> questions) throws ParseException {
        {
            for (Object questionObject : jQuestions) {
                    JSONObject jQuestion = (JSONObject) questionObject;
                QuestionType type = QuestionType.getQuestionType((String) jQuestion.get("Type"));
                AbstractQuestion newQuestion;
                switch(type) {
                    case FREE:
                        newQuestion = new FreeQuestion((String) jQuestion.get("Question"),
                                                       (String) jQuestion.get("Answer"),
                                                       (String) jQuestion.get("Categories"));
                        break;
                    case NUMBER:
                        newQuestion = new NumberQuestion((String) jQuestion.get("Question"),
                                                         ((Long) jQuestion.get("Answer")).intValue(),
                                                         ((Long) jQuestion.get("Precision")).intValue(),
                                                         (String) jQuestion.get("Categories"));
                        break;
                    case MULTI:
                        newQuestion = new ChoiceQuestion((String) jQuestion.get("Question"),
                                                          readStringArray(jQuestion,"Choices"),
                                                        (String) jQuestion.get("Correct"),
                                                        (String) jQuestion.get("Categories"));
                        break;
                    case SINGLE:
                        newQuestion = new SingleChoiceQuestion((String) jQuestion.get("Question"),
                                                         readStringArray(jQuestion,"Choices"),
                                                        (String) jQuestion.get("Correct"),
                                                        (String) jQuestion.get("Categories"));
                        break;
                    default:
                        throw new ParseException(ParseException.ERROR_UNEXPECTED_TOKEN);
                }
                questions.add(newQuestion);
            }
        }
    }

    private static String[] readStringArray(JSONObject jQuestion, String key) {
        JSONArray jAnswers = (JSONArray) jQuestion.get(key);
        List<String> answers= new ArrayList<>();
        for(Object answerObject : jAnswers) {
            answers.add((String) answerObject);
        }
        return answers.toArray(new String[0]);
    }
    
    public int[] loadQuestionsFromDataFile(File file, List<Integer> questionIds) throws FileNotFoundException {
        Collections.sort(questionIds);
        int found = 0;
        try {
            int line = 1;
            try (Scanner reader = new Scanner(file, StandardCharsets.UTF_8.name())) {
                for(Integer questionId: questionIds) {
                    try {
                        while(line<questionId && reader.hasNext()) {
                            reader.nextLine();
                            line++;
                        }
                        if(reader.hasNext()) {
                            StringTokenizer tokenizer = new StringTokenizer(reader.nextLine(),";");
                            String questionCategories = tokenizer.nextToken();
                            AbstractQuestion question = questionFromString(tokenizer, questionCategories);
                            question.setId(line);
                            addQuestion(question,-1);
                            found++;
                            line++;
                        }
                    } catch (ParseException | NoSuchElementException ex) {
                        Logger.getLogger(QuizGame.class.getName()).log(Level.SEVERE, 
                                         "Error reading questions from data file in line "+line
                                        +". Question skipped. ");
                        line++;
                    }
                }
                warnIfStoppedEarly(reader, file);
            }
        } catch (FileNotFoundException ex) {
            MiniGamesPlugin.getPluginInstance().getLogger().log(Level.SEVERE, null, ex);
            throw ex;
        }
        return new int[]{found,found};

    }
    
    public int[] loadQuestionsFromDataFile(File file, String quizCategories, 
                                          boolean matchAllCategories, int maxNumber) throws FileNotFoundException {
        List<AbstractQuestion> newQuestions = new ArrayList<>();
        boolean loadAll = quizCategories.equalsIgnoreCase("all");
        int found=0;
        try {
            int line = 0;
            try (Scanner reader = new Scanner(file, StandardCharsets.UTF_8.name())) {
                while(reader.hasNext()){
                    try {
                        line++;
                        StringTokenizer tokenizer = new StringTokenizer(reader.nextLine(),";");
                        String questionCategories = tokenizer.nextToken();
                        if(loadAll || isQuestionInQuizCategories(quizCategories, questionCategories, matchAllCategories)) {
                            AbstractQuestion newQuestion = questionFromString(tokenizer, questionCategories);
                            newQuestion.setId(line);
                            newQuestions.add(newQuestion);
                        }
                    } catch (ParseException | NoSuchElementException ex) {
                        Logger.getLogger(QuizGame.class.getName()).log(Level.SEVERE, 
                                         "Error reading questions from data file in line "+line
                                        +". Question skipped. ");
                    }
                }
                warnIfStoppedEarly(reader, file);
                found=newQuestions.size();
                while(newQuestions.size()>maxNumber) {
                    //int random = new Double(Math.floor(Math.random()*newQuestions.size())).intValue();
                    int random = NumericUtil.getRandom(0, newQuestions.size()-1);
                    if(random >= newQuestions.size()) {
                        random = newQuestions.size()-1;
                    }
                    newQuestions.remove(random);
                }
                for(AbstractQuestion question: newQuestions) {
                    addQuestion(question,-1);
                }
            }
        } catch (FileNotFoundException ex) {
            MiniGamesPlugin.getPluginInstance().getLogger().log(Level.SEVERE, null, ex);
            throw ex;
        }
        return new int[]{found,newQuestions.size()};
    }
    
    private AbstractQuestion questionFromString(StringTokenizer tokenizer, String questionCategories) throws ParseException {
        QuestionType type = getQuestionType(StringUtil.parseInt(tokenizer.nextToken()));
        String question = tokenizer.nextToken();
        String[] choices = new String[]{"","","",""};
        if(type.equals(QuestionType.MULTI) || type.equals(QuestionType.SINGLE)) {
            for(int i = 0; i<4; i++) {
                choices[i] = tokenizer.nextToken();
            }
        }
        String answer = tokenizer.nextToken();
        AbstractQuestion newQuestion;
        switch(type) {
            case FREE:
                newQuestion = new FreeQuestion(question,answer,questionCategories);
                break;
            case NUMBER:
                int precision = StringUtil.parseInt(tokenizer.nextToken());
                int answerInt = StringUtil.parseInt(answer);
                newQuestion = new NumberQuestion(question,
                                                 answerInt,
                                                 precision,questionCategories);
                break;
            case MULTI:
                newQuestion = new ChoiceQuestion(question,
                                                 choices,
                                                 answer,questionCategories);
                break;
            case SINGLE:
                newQuestion = new SingleChoiceQuestion(question,
                                                choices,
                                                answer,questionCategories);
                break;
            default:
                throw new ParseException(ParseException.ERROR_UNEXPECTED_TOKEN);
        }
        return newQuestion;
    }
    
    /**
     * The questions questionTable.dat can't hold, numbered from 1 as {@code /game question list} numbers them. The
     * table is one {@code ;}-separated line per question, with no escaping, so a {@code ;} or a line break in any of a
     * question's texts would split its line (R35 b). The forms refuse a {@code ;} (R34), but 2.6.3's
     * {@code submitted.json} and quiz files can still hold either.
     */
    public List<Integer> questionsTheTableCantHold() {
        List<Integer> refused = new ArrayList<>();
        for(int i = 0; i < questions.size(); i++) {
            if(!fitsTheTable(questions.get(i))) {
                refused.add(i + 1);
            }
        }
        return refused;
    }

    private static boolean fitsTheTable(AbstractQuestion question) {
        List<String> texts = new ArrayList<>(List.of(String.valueOf(question.getCategories()),
                String.valueOf(question.getQuestion()), String.valueOf(question.getCorrectAnswer())));
        if(question instanceof ChoiceQuestion choice && choice.getAnswers() != null) {
            for(String answer : choice.getAnswers()) {
                texts.add(String.valueOf(answer));
            }
        }
        for(String text : texts) {
            // the separator, and every line break a Scanner's nextLine() ends a line at
            if(text.chars().anyMatch(c -> c == ';' || c == '\n' || c == '\r' || c == 0x85 || c == 0x2028
                    || c == 0x2029)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Adds the quiz's new questions to the table and rewrites the lines of the ones loaded from it. Writes nothing,
     * and throws, when a question can't go into the table ({@link #questionsTheTableCantHold()}): acceptquestions
     * checks that first and says which.
     */
    public void saveQuestionsToDataFile(File file) throws FileNotFoundException, IOException {
        if(!questionsTheTableCantHold().isEmpty()) {
            throw new IllegalStateException("Questions " + questionsTheTableCantHold() + " hold a ';' or a line "
                    + "break, which " + file.getName() + " can't store; nothing was written.");
        }
        for(AbstractQuestion question: questions) {
            if(question.getId()!=0) {
                storeQuestionsToDataFile(file);
                return;
            }
        }
        addQuestionsToDataFile(file);
    }
    
    /** Append stays here: accepting new questions really only adds lines to the end of the table. */
    private void addQuestionsToDataFile(File file) throws FileNotFoundException, IOException {
        boolean needsLineBreak = false;
        if(file.length()>0) {
            try (RandomAccessFile existing = new RandomAccessFile(file, "r")) {
                existing.seek(existing.length()-1);
                int last = existing.read();
                needsLineBreak = last!='\n' && last!='\r';
            }
        }
        try (OutputStreamWriter fw = new OutputStreamWriter(new FileOutputStream(file, true), StandardCharsets.UTF_8); 
             PrintWriter writer = new PrintWriter(fw)) {
            if(needsLineBreak) {
                // A table without a final line break would glue the first new line onto its last question.
                writer.println();
            }
            for(AbstractQuestion question: questions) {
                writer.println(questionToString(question));
            }
        }
    }
    
    private void storeQuestionsToDataFile(File file) throws FileNotFoundException, IOException {
        List<AbstractQuestion> saveQuestions = new ArrayList<>();
        saveQuestions.addAll(questions);
        Comparator<AbstractQuestion> comp = new Comparator<AbstractQuestion>(){
            @Override
            public int compare(AbstractQuestion o1, AbstractQuestion o2) {
                if(o1.getId()==0) return 1;
                if(o2.getId()==0) return -1;
                if(o1.getId()==o2.getId()) return 0;
                return (o1.getId()<o2.getId()?-1:1);
            }
        };
        Collections.sort(saveQuestions, comp);
        // This rewrites the whole table, so it goes through AtomicFiles (fix 1.1). 2.6.3 appended to a leftover
        // questionTable.dat.tmp, then deleted the table and renamed the temp file over it.
        StringWriter rewritten = new StringWriter();
        try (PrintWriter writer = new PrintWriter(rewritten);
             Scanner reader = new Scanner(file, StandardCharsets.UTF_8.name())) {
            int line = 1;
            try {
                for(AbstractQuestion question: saveQuestions) {
                    int id = question.getId();
                    if(id==0) {
                        while(reader.hasNext()) {
                            writer.println(reader.nextLine());
                        }
                        writer.println(questionToString(question));
                    } else {
                        while(line<id) {
                            writer.println(reader.nextLine());
                            line++;
                        }
                        reader.nextLine();
                        String str = questionToString(question);
                        writer.println(str);
                        line++;
                    }
                }
                while(reader.hasNext()) {
                    String str =reader.nextLine();
                    writer.println(str);
                }
            } catch (NoSuchElementException ex) {
                refuseIfMalformed(reader, file);
                throw ex;
            }
            refuseIfMalformed(reader, file);
        }
        AtomicFiles.writeString(file.toPath(), rewritten.toString());
    }
    
    /**
     * A Scanner treats malformed input (a byte that is not UTF-8) as the end of the file. A rewrite that went on
     * would cut the table there, and question ids are line numbers, so it refuses and writes nothing.
     */
    private static void refuseIfMalformed(Scanner reader, File file) throws IOException {
        if(reader.ioException()!=null) {
            throw new IOException("Table "+file.getName()+" holds bytes that are not UTF-8 (line "
                    +"endings aside); nothing was written.", reader.ioException());
        }
    }

    /** The loads keep 2.6.3's Scanner reading, but say so when it stopped early on malformed input. */
    private static void warnIfStoppedEarly(Scanner reader, File file) {
        if(reader.ioException()!=null) {
            MiniGamesPlugin.getPluginInstance().getLogger().warning("Question table "+file.getName()
                    +" holds bytes that are not UTF-8; reading stopped early, later questions were not loaded.");
        }
    }

    private String questionToString(AbstractQuestion question) {
        String line = question.getCategories()+";"+
                +getQuestionTypeNumber(question.getType())+";"
                +question.getQuestion()+";";
        switch(question.getType()) {
            case FREE:
                line = line+question.getCorrectAnswer();
                break;
            case NUMBER:
                line = line+question.getCorrectAnswer()+";"+((NumberQuestion)question).getPrecision();
                break;
            case SINGLE:
            case MULTI:
                for(String choice: ((ChoiceQuestion)question).getAnswers()) {
                    line = line+choice+";";
                }
                line = line+((ChoiceQuestion)question).getCorrectAnswer();
                break;
        }
        return line;
    }
    
    private boolean isQuestionInQuizCategories(String quizCategories, 
                                               String questionCategories,
                                               boolean matchAllCategories) {
        String wantedCategories= "";
        String excludedCategories="";
        boolean exclude = false;
        for(char character: quizCategories.toCharArray()) {
            if(character=='-') {
                exclude = true; 
            } else {
                if(exclude) {
                    excludedCategories+=character;
                } else {
                    wantedCategories+=character;
                }
                exclude = false;
            }
        }
        if(checkWantedCategories(wantedCategories, questionCategories, matchAllCategories)) {
            return checkExcludedCategories(excludedCategories, questionCategories);
        } else {
            return false;
        }
    }

    public boolean isStarted(){return started;}
    
    private boolean checkWantedCategories(String wantedQuizCategories,
                                     String questionCategories,
                                     boolean matchAllCategories) {
        for(char character: wantedQuizCategories.toCharArray()) {
            if(matchAllCategories) {
                if(questionCategories.indexOf(character)<0) {
                    return false;
                }
            } else {
                if(questionCategories.indexOf(character)>=0) {
                    return true;
                }
            }
        }
        return matchAllCategories;
    }
    
    private boolean checkExcludedCategories(String excludedCategories,
                                            String questionCategories) {
        for(char character: excludedCategories.toCharArray()) {
            if(questionCategories.indexOf(character)>=0) {
                return false;
            }
        }
        return true;
    }
    
    private QuestionType getQuestionType(int index) {
        switch(index) {
            case 1: return QuestionType.FREE;
            case 2: return QuestionType.NUMBER;
            case 3: return QuestionType.SINGLE;
            case 4: return QuestionType.MULTI;
        }
        return QuestionType.FREE;
    }
    
    private int getQuestionTypeNumber(QuestionType type) {
        switch(type) {
            case FREE: return 1;
            case NUMBER: return 2;
            case SINGLE: return 3;
            case MULTI: return 4;
            default: return 1;
        }
    }
    
    private void sendManagerWinnerInfo(Player manager) {
        messages().sendInfo(manager, "There is no single winner. You can add more questions or announce multiple winners with /game winner");
    }

    public List<AbstractQuestion> getQuestions() {
        return questions;
    }

    public boolean isRandomChoices() {
        return randomChoices;
    }

    /** The online players who still have the question that is out to answer. */
    public List<Player> getPlayersInQuestion() {
        List<Player> result = new ArrayList<>();
        for(UUID id : playersInQuestion.keySet()) {
            Player player = Bukkit.getPlayer(id);
            if(player != null) {
                result.add(player);
            }
        }
        return result;
    }

    public void QuizGameWinner(Player player){
        AbstractGame game = getGame(player);
        QuizGame quizgame = (QuizGame) game;
        if(!quizgame.announceWinner(true)){
            sendNoWinnerMessage(player);
        }
    }

    private void sendNoWinnerMessage(Player player) {
        messages().sendError(player, "There is no winner.");
    }
}
