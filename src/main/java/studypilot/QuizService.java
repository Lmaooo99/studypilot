package studypilot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONException;

public class QuizService {
    private final Map<QuestionType, QuestionCreator> creators = new HashMap<>();
    private final LLMClient llmClient;
    private final PromptTemplates templates;
    private final ResponseParser parser;
    private final QuizRepository repository;
    private final RetrievalStrategy retrieval;
    private final ProgressTracker tracker;
    private final QuizGrader grader;

    public QuizService(LLMClient llmClient, PromptTemplates templates, ResponseParser parser,
                       QuizRepository repository, RetrievalStrategy retrieval, ProgressTracker tracker) {
        this.llmClient = llmClient;
        this.templates = templates;
        this.parser = parser;
        this.repository = repository;
        this.retrieval = retrieval;
        this.tracker = tracker;
        grader = new QuizGrader(llmClient, templates, parser);
        creators.put(QuestionType.MULTIPLE_CHOICE, new MCQQuestionCreator());
        creators.put(QuestionType.TRUE_FALSE, new TrueFalseQuestionCreator());
        creators.put(QuestionType.SHORT_ANSWER, new ShortAnswerQuestionCreator());
    }

    public Quiz createQuiz(Course course, String topic, int count, Difficulty difficulty, List<QuestionType> types) {
        return createQuiz(course, topic, count, difficulty, types, false);
    }

    Quiz createQuiz(Course course, String topic, int count, Difficulty difficulty, List<QuestionType> types, boolean brief) {
        validateRequest(topic, count, difficulty, types);
        List<Chunk> chunks = retrieval.retrieve(topic, course.getChunks(), 5);
        if (chunks.isEmpty()) {
            throw new IllegalArgumentException("No relevant material was found. Import notes or choose a topic from them.");
        }
        Map<QuestionType, Integer> targets = questionTargets(count, types);
        List<Question> questions = new ArrayList<>();
        String errorMessage = "";
        for (int attempt = 0; attempt < 3 && questions.size() < count; attempt++) {
            List<QuestionType> neededTypes = neededTypes(types, targets, questions);
            String prompt = templates.quizPrompt(topic, count - questions.size(), difficulty, neededTypes, chunks);
            if (brief) {
                prompt += "\nUse short questions and short answer choices in plain language. "
                        + "Ask one thing at a time and aim for a short phrase per choice. Keep the requested difficulty.";
            }
            for (Question question : questions) {
                prompt += "\nDo not repeat this accepted question: " + question.getText();
            }
            LLMResponse response = llmClient.generate(prompt);
            if (!response.isSuccess() && !response.getErrorMessage().isBlank()) {
                errorMessage = response.getErrorMessage();
            }
            if (response.isSuccess()) {
                try {
                    addQuestions(parser.parseRawQuestions(response.getText()), questions, targets);
                } catch (JSONException e) {
                    // Keep accepted questions and request the missing ones in the next round.
                }
            }
        }
        if (questions.isEmpty()) {
            String failure = "No valid quiz questions were generated after two retries. No quiz was saved.";
            if (!errorMessage.isEmpty()) {
                failure += " Last model error: " + errorMessage;
            }
            throw new IllegalStateException(failure);
        }
        Quiz quiz = new Quiz(course.getId(), topic, difficulty, questions);
        repository.saveQuiz(quiz);
        return quiz;
    }

    private void validateRequest(String topic, int count, Difficulty difficulty, List<QuestionType> types) {
        if (topic == null || topic.isBlank()) {
            throw new IllegalArgumentException("Enter a quiz topic.");
        }
        if (count < 1 || count > 50) {
            throw new IllegalArgumentException("Request between 1 and 50 quiz questions.");
        }
        if (difficulty == null || types == null || types.isEmpty()) {
            throw new IllegalArgumentException("Choose a difficulty and at least one question type.");
        }
        List<QuestionType> selected = new ArrayList<>();
        for (QuestionType type : types) {
            if (type == null || selected.contains(type)) {
                throw new IllegalArgumentException("Choose each question type at most once.");
            }
            selected.add(type);
        }
        if (count < types.size()) {
            throw new IllegalArgumentException("Request at least one question for each selected type.");
        }
    }

    private Map<QuestionType, Integer> questionTargets(int count, List<QuestionType> types) {
        Map<QuestionType, Integer> targets = new HashMap<>();
        for (int i = 0; i < types.size(); i++) {
            int target = count / types.size();
            if (i < count % types.size()) {
                target++;
            }
            targets.put(types.get(i), target);
        }
        return targets;
    }

    private int countType(List<Question> questions, QuestionType type) {
        int count = 0;
        for (Question question : questions) {
            if (question.getType() == type) {
                count++;
            }
        }
        return count;
    }

    private List<QuestionType> neededTypes(List<QuestionType> types, Map<QuestionType, Integer> targets,
                                          List<Question> questions) {
        List<QuestionType> needed = new ArrayList<>();
        for (QuestionType type : types) {
            if (countType(questions, type) < targets.get(type)) {
                needed.add(type);
            }
        }
        return needed;
    }

    private void addQuestions(List<RawQuestion> proposed, List<Question> questions, Map<QuestionType, Integer> targets) {
        for (RawQuestion raw : proposed) {
            QuestionType type = raw.getType();
            if (!targets.containsKey(type) || countType(questions, type) >= targets.get(type)
                    || containsQuestion(questions, raw.getText())) {
                continue;
            }
            try {
                questions.add(creators.get(type).buildQuestion(raw));
            } catch (IllegalArgumentException e) {
                // Invalid answers, options or rubrics are discarded before saving.
            }
        }
    }

    private boolean containsQuestion(List<Question> questions, String text) {
        for (Question question : questions) {
            if (question.getText().equalsIgnoreCase(text.trim())) {
                return true;
            }
        }
        return false;
    }

    public DifficultySuggestion suggestDifficulty(String courseId, String topic) {
        if (topic == null || topic.isBlank()) {
            throw new IllegalArgumentException("Enter a quiz topic.");
        }
        double accuracy = tracker.getAccuracy(courseId, topic);
        int gradedCount = tracker.getGradedCount(courseId, topic);
        ConceptStats topicStats = getQuizTopicStats(courseId, topic);
        if (topicStats != null && topicStats.getGradedCount() >= gradedCount) {
            accuracy = topicStats.getAccuracy();
            gradedCount = topicStats.getGradedCount();
        }
        Difficulty level = chooseDifficulty(accuracy, gradedCount);
        String reason = "No graded answers for this topic; using MEDIUM.";
        if (gradedCount > 0) {
            reason = "Accuracy " + Math.round(accuracy * 100) + "% over " + gradedCount + " graded answers.";
            if (gradedCount < 5) {
                reason += " At least 5 are needed; using MEDIUM.";
            }
        }
        return new DifficultySuggestion(level, accuracy, gradedCount, reason);
    }

    // Use the larger graded sample; prefer the quiz topic on a tie.
    // Keep each question's concept for F09.
    // Older quizzes also work: their stored topic and results do not need changing.
    private ConceptStats getQuizTopicStats(String courseId, String topic) {
        List<String> quizIds = new ArrayList<>();
        for (Quiz quiz : repository.listQuizzes(courseId)) {
            if (quiz.getTopic().trim().equalsIgnoreCase(topic.trim())) {
                quizIds.add(quiz.getId());
            }
        }
        if (quizIds.isEmpty()) {
            return null;
        }
        ConceptStats stats = new ConceptStats(topic, 0, 0);
        for (QuizAttempt attempt : repository.listAttempts(courseId)) {
            if (attempt.isSubmitted() && quizIds.contains(attempt.getQuizId())) {
                for (QuestionResult result : attempt.getResults()) {
                    if (result.getStatus() == GradingStatus.GRADED) {
                        stats.addResult(result.isCorrect());
                    }
                }
            }
        }
        return stats;
    }

    private Difficulty chooseDifficulty(double accuracy, int gradedCount) {
        if (gradedCount < 5) {
            return Difficulty.MEDIUM;
        } else if (accuracy < 0.5) {
            return Difficulty.EASY;
        } else if (accuracy >= 0.8) {
            return Difficulty.HARD;
        }
        return Difficulty.MEDIUM;
    }

    public Quiz getQuiz(String courseId, String quizId) {
        Quiz quiz = repository.loadQuiz(quizId);
        if (!quiz.getCourseId().equals(courseId)) {
            throw new IllegalArgumentException("Quiz not found in this course.");
        }
        return quiz;
    }

    public List<Quiz> listQuizzes(String courseId) {
        return repository.listQuizzes(courseId);
    }

    public QuizAttempt startAttempt(String courseId, String quizId) {
        Quiz quiz = getQuiz(courseId, quizId);
        QuizAttempt attempt = new QuizAttempt(quiz.getId(), courseId);
        repository.saveAttempt(attempt);
        return attempt;
    }

    public QuizAttempt getAttempt(String courseId, String attemptId) {
        QuizAttempt attempt = repository.loadAttempt(attemptId);
        if (!attempt.getCourseId().equals(courseId)) {
            throw new IllegalArgumentException("Quiz attempt not found in this course.");
        }
        return attempt;
    }

    public List<QuizAttempt> listAttempts(String courseId) {
        return repository.listAttempts(courseId);
    }

    public QuizAttempt submitAttempt(String courseId, String attemptId, Map<String, String> answers) {
        QuizAttempt attempt = getAttempt(courseId, attemptId);
        Quiz quiz = getQuiz(courseId, attempt.getQuizId());
        if (!attempt.isSubmitted()) {
            attempt.submit(checkedAnswers(quiz, answers));
            grader.grade(quiz, attempt);
        }
        // Retry progress/history persistence, without grading or replacing saved answers again.
        return saveResults(attempt);
    }

    private QuizAttempt saveResults(QuizAttempt attempt) {
        repository.saveAttempt(attempt);
        tracker.recordQuizAttempt(attempt);
        try {
            repository.saveAttempt(attempt);
        } catch (IllegalStateException e) {
            tracker.addStorageWarning("The submitted attempt is saved, but its counted flags could not be updated. "
                    + "Progress recovery uses saved attempt and question IDs to avoid counting twice.");
        }
        return attempt;
    }

    public QuizAttempt retryPendingGrading(String courseId, String attemptId) {
        QuizAttempt attempt = getAttempt(courseId, attemptId);
        if (!attempt.isSubmitted()) {
            throw new IllegalArgumentException("Submit the attempt before retrying grading.");
        }
        if (attempt.getPendingCount() == 0) {
            return saveResults(attempt);
        }
        Quiz quiz = getQuiz(courseId, attempt.getQuizId());
        grader.regradePending(quiz, attempt);
        return saveResults(attempt);
    }

    public ShortAnswerQuestion getPendingQuestion(String courseId, String attemptId, String questionId) {
        QuizAttempt attempt = getAttempt(courseId, attemptId);
        Quiz quiz = getQuiz(courseId, attempt.getQuizId());
        return pendingQuestion(quiz, attempt, questionId);
    }

    private ShortAnswerQuestion pendingQuestion(Quiz quiz, QuizAttempt attempt, String questionId) {
        if (!attempt.isSubmitted()) {
            throw new IllegalArgumentException("Submit the attempt before resolving pending answers.");
        }
        Question question = quiz.getQuestion(questionId);
        if (!(question instanceof ShortAnswerQuestion)
                || attempt.getResult(questionId).getStatus() != GradingStatus.PENDING) {
            throw new IllegalArgumentException("Only pending short answers can be self-graded.");
        }
        return (ShortAnswerQuestion) question;
    }

    public QuizAttempt selfGrade(String courseId, String attemptId, String questionId, boolean correct) {
        QuizAttempt attempt = getAttempt(courseId, attemptId);
        Quiz quiz = getQuiz(courseId, attempt.getQuizId());
        Question question = pendingQuestion(quiz, attempt, questionId);
        int points = 0;
        String explanation = "Student self-assessment: incorrect.";
        if (correct) {
            points = question.getPoints();
            explanation = "Student self-assessment: correct.";
        }
        attempt.replacePendingResult(new QuestionResult(question, GradingStatus.GRADED, points, explanation));
        return saveResults(attempt);
    }

    private Map<String, String> checkedAnswers(Quiz quiz, Map<String, String> answers) {
        if (answers == null) {
            throw new IllegalArgumentException("Supply answers for this attempt.");
        }
        for (String id : answers.keySet()) {
            quiz.getQuestion(id);
            if (answers.get(id) == null) {
                throw new IllegalArgumentException("Answer values must be text.");
            }
        }
        Map<String, String> checked = new HashMap<>();
        List<Question> questions = quiz.getQuestions();
        for (int i = 0; i < questions.size(); i++) {
            Question question = questions.get(i);
            String answer = answers.getOrDefault(question.getId(), "").trim();
            checkAnswerFormat(question, answer, i + 1);
            checked.put(question.getId(), answer);
        }
        return checked;
    }

    // Objective answers must be an option number or true/false, so a typing mistake such as "B"
    // is rejected before saving instead of being graded wrong for good. Blank answers are allowed.
    private void checkAnswerFormat(Question question, String answer, int number) {
        if (answer.isEmpty()) {
            return;
        }
        if (question instanceof MultipleChoiceQuestion) {
            int optionCount = ((MultipleChoiceQuestion) question).getOptions().size();
            for (int option = 1; option <= optionCount; option++) {
                if (answer.equals(Integer.toString(option))) {
                    return;
                }
            }
            throw new IllegalArgumentException("Question " + number + ": enter an option number from 1 to "
                    + optionCount + ". No answers were saved.");
        }
        if (question instanceof TrueFalseQuestion
                && !answer.equalsIgnoreCase("true") && !answer.equalsIgnoreCase("false")) {
            throw new IllegalArgumentException("Question " + number + ": enter true or false. No answers were saved.");
        }
    }
}
