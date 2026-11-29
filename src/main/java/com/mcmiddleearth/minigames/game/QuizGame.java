/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package com.mcmiddleearth.minigames.game;

import com.mcmiddleearth.minigames.MiniGamesPlugin;
import com.mcmiddleearth.minigames.conversation.quiz.AskQuestionConversationFactory;
import com.mcmiddleearth.minigames.data.AtomicFiles;
import com.mcmiddleearth.minigames.data.PluginData;
import com.mcmiddleearth.minigames.data.QuizJson;
import com.mcmiddleearth.minigames.quizQuestion.*;
import com.mcmiddleearth.minigames.scoreboard.QuizGameScoreboard;
import com.mcmiddleearth.pluginutil.NumericUtil;
import com.mcmiddleearth.pluginutil.PlayerUtil;
import com.mcmiddleearth.pluginutil.StringUtil;
import com.mcmiddleearth.pluginutil.TitleUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Effect;
import org.bukkit.OfflinePlayer;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.conversations.Conversation;
import org.bukkit.conversations.Conversation.ConversationState;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.json.simple.parser.ParseException;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.logging.Level;
import java.util.logging.Logger;

import static com.mcmiddleearth.minigames.data.PluginData.getGame;


/**
 *
 * @author Eriol_Eandur
 */
public class QuizGame extends AbstractGame {

    private final List<AbstractQuestion> questions = new ArrayList<>();
    
    private boolean randomQuestions = true;
    private boolean randomChoices = true;

    private boolean started = false;
    
    private int nextQuestion = 0;

    private int answerTime = 30; //seconds
    
    private final Map<Player,Conversation> playersInQuestion = new HashMap<>();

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
        bar.setTitle(ChatColor.YELLOW+"Quiz");
        bar.setProgress(1.0);
        bar.setVisible(true);
        this.bar = bar;
    }

    @Override
    public void addPlayer(Player player) {
        super.addPlayer(player);
        ((QuizGameScoreboard)getBoard()).addPlayer(player.getName());
        bar.addPlayer(player);
    }
    
    @Override
    public void playerMove(PlayerMoveEvent event) {
        //overrides limited game area in AbstractGame
    }
   
    @Override
    public String getGameChatTag(Player player) {
        if(player.getUniqueId().equals(UUID.fromString("b8d1ce5c-2b38-428c-9bb8-c8ee6ad58c4b")))
            return ChatColor.DARK_RED + "<Game Master ";
        if(PlayerUtil.isSame(getManager(), player)) {
            return ChatColor.DARK_AQUA + "<Host ";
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
        ((QuizGameScoreboard)getBoard()).addQuestion();
    }
    
    public void removeQuestion(int index) {
        questions.remove(index);
        ((QuizGameScoreboard)getBoard()).removeQuestion();
    }
    
    public void resetQuestions() {
        nextQuestion = 0;
        for(AbstractQuestion search: questions) {
            search.setAnswered(false);
        }
        ((QuizGameScoreboard)getBoard()).restart();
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
    
    public void sendQuestion() {
        if(hasNextQuestion()) {
            started = true;
            AbstractQuestion question = getNextQuestion();
            nextQuestion++;
            question.setAnswered(true);
            bar.setProgress(1.0);
            ((QuizGameScoreboard)getBoard()).startQuestion(answerTime, this.countOnlinePlayer(),bar);
            AskQuestionConversationFactory askQuestionFactory 
                    = new AskQuestionConversationFactory(MiniGamesPlugin.getPluginInstance(),answerTime);
            for (Player player : getOnlinePlayers()) {
                if(player.isConversing()) {
                    PluginData.getMessageUtil().sendErrorMessage(player, "Can't send the next quiz question to you as you are already in another conversation.");
                } else {
                    player.playEffect(player.getLocation(), Effect.CLICK1,0);
                    Conversation newConvo = askQuestionFactory.start(player, this, question);
                    playersInQuestion.put(player,newConvo);
                }
                
            }
            if(!isInGame(this.getManager())) {
                Player onlineManager = Bukkit.getPlayer(this.getManager().getUniqueId());
                if(onlineManager!=null) {
                    String[] details = question.getDetails();
                    for(String line:details) {
                        onlineManager.sendMessage(line);
                    }
                           /*hatColor.YELLOW+"[Question] "+ChatColor.GOLD
                                              +question.getQuestion()); 
                    onlineManager.sendMessage(ChatColor.GREEN+"[Answer] "+ChatColor.DARK_GREEN
                                              +question.); 
                    if(question instanceof NumberQuestion) {
                        onlineManager.sendMessage(ChatColor.GREEN+"[Precision] "+ChatColor.DARK_GREEN
                                                  +((NumberQuestion)question).getPrecision()); 
                    }*/
                }
            }
        }
    }

    public void stopQuestion() {
        ((QuizGameScoreboard)getBoard()).stopQuestion();
        removeAllPlayersFromQuestion();
        bar.setProgress(1.0);
        if(!hasNextQuestion()) {
            bar.setTitle(ChatColor.YELLOW+"Quiz");
            if(!announceWinner(false)) {
                Player manager = Bukkit.getPlayer(getManager().getUniqueId());
                if(manager!=null) {
                    sendManagerWinnerInfo(manager);
                }
            }
        }
    }
    
    public boolean announceWinner(boolean allowEqual) {
        int maxScore = 0;
        List<Player> winner = new ArrayList<>();
        boolean equalMaxScore = true;
        for(Player player: getOnlinePlayers()) {
            int score = ((QuizGameScoreboard)getBoard()).getScore(player.getName());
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
            for(Player player: winner) {
                getWinHighscore().setQuizWin(player.getUniqueId());
                TitleUtil.showTitle(player, ChatColor.GOLD+"Congrats","You won the quiz game.");
                String winnerNames = winner.get(0).getName();
                for(int i=1;i<winner.size()-1;i++) {
                    winnerNames = winnerNames + ", "+winner.get(i).getName();
                }
                if(winner.size()>1) {
                    winnerNames = winnerNames + " and "+winner.get(winner.size()-1).getName();
                }
                TitleUtil.showTitleAll(getOnlinePlayers(), winner, ChatColor.BLUE+"Game Over", winnerNames+" won the quiz.");
                Player manager = Bukkit.getPlayer(getManager().getUniqueId());
                if(manager!=null && !PluginData.isInGame(manager)) {
                    TitleUtil.showTitle(manager, ChatColor.BLUE+"Game Over", winnerNames+" won the quiz.");
                }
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
        removeAllPlayersFromQuestion();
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
            Conversation convo = playersInQuestion.get(onlinePlayer);
            if(convo != null && convo.getState().equals(ConversationState.STARTED)) {
                convo.abandon();
            }
        }
    }
    
    private void removeAllPlayersFromQuestion() {
        List<Conversation> foundConvos = new ArrayList<>();
        for(Player player: playersInQuestion.keySet()) {
            Conversation convo = playersInQuestion.get(player);
            if(convo != null && convo.getState().equals(ConversationState.STARTED)) {
                foundConvos.add(convo);
            }
        }
        for(Conversation convo:foundConvos) {
            convo.abandon();
        }
        playersInQuestion.clear();
    }

    public void removePlayerFromQuestion(Player player) {
        Player found = null;
        for(Player search: playersInQuestion.keySet()) {
            if(search.getUniqueId()==player.getUniqueId()) {
                found = search; break;
            }
        }
        if(found!=null) {
            playersInQuestion.remove(found);
            ((QuizGameScoreboard)getBoard()).playerFinished();
            /*Player onlineManager = Bukkit.getPlayer(this.getManager().getUniqueId());
            if(onlineManager!=null) {
                PluginData.getMessageUtil().sendInfoMessage(onlineManager,found.getName()+" left the question conversation.");
            }*/
        }
    }
    
    public void incrementScore(Player player) {
        ((QuizGameScoreboard)getBoard()).score(player.getName());
    }
    
    public void clearQuestions() {
        if(isPlayerInQuestion()) {
            stopQuestion();
        }
        questions.clear();
        ((QuizGameScoreboard)getBoard()).clearQuestions();
        resetQuestions();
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
    
    public void saveQuestionsToDataFile(File file) throws FileNotFoundException, IOException {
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
        PluginData.getMessageUtil().sendInfoMessage(manager, "There is no single winner. You can add more questions or announce multiple winners with /game winner");

    }

    public List<AbstractQuestion> getQuestions() {
        return questions;
    }

    public boolean isRandomChoices() {
        return randomChoices;
    }

    public Map<Player, Conversation> getPlayersInQuestion() {
        return playersInQuestion;
    }

    public void QuizGameWinner(Player player){
        AbstractGame game = getGame(player);
        QuizGame quizgame = (QuizGame) game;
        if(!quizgame.announceWinner(true)){
            sendNoWinnerMessage(player);
        }
    }

    private void sendNoWinnerMessage(Player player) {
        PluginData.getMessageUtil().sendErrorMessage(player, "There is no winner.");
    }
}
