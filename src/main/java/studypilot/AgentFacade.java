package studypilot;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public class AgentFacade {
    private final CourseService courseService;
    private final SummaryService summaryService;
    private final ConceptService conceptService;
    private final QuestionAnswerService questionAnswerService;
    private final FlashcardService flashcardService;
    private final QuizService quizService;
    private final WeakTopicAnalyzer weakTopicAnalyzer;
    private final StudyPlanGenerator studyPlanGenerator;
    private final AgentController agentController;
    private final ProgressTracker progressTracker;
    private final ProgressRepository progressRepository;
    private final HistoryRecorder historyRecorder;
    private final ProgressRestorer progressRestorer;
    private final CourseRepository courseRepository;
    private final QuizRepository quizRepository;
    private final StudyPlanRepository planRepository;

    public AgentFacade(AppConfig config) {
        this(config, new OpenAIAdapter(config.getModel(), new OpenAIApiClient(config), config.getReasoningEffort()));
    }

    public AgentFacade(AppConfig config, LLMClient llmClient) {
        this(config, llmClient, new ToolManager());
    }

    AgentFacade(AppConfig config, LLMClient llmClient, ToolManager tools) {
        courseRepository = new CourseRepository(config.getDataDirectory());
        PromptTemplates templates = new PromptTemplates();
        ResponseParser parser = new ResponseParser();
        courseService = new CourseService(courseRepository);
        summaryService = new SummaryService(llmClient, templates, courseRepository);
        conceptService = new ConceptService(llmClient, templates, parser, courseRepository);

        RetrievalStrategy retrieval;
        if (config.getRetrievalMode().equals("keyword")) {
            retrieval = new KeywordRetrieval();
        } else {
            retrieval = new TfIdfRetrieval();
        }
        questionAnswerService = new QuestionAnswerService(retrieval, llmClient, templates, parser, new CitationValidator());
        progressRepository = new ProgressRepository(config.getDataDirectory());
        progressTracker = new ProgressTracker(progressRepository);
        historyRecorder = new HistoryRecorder(progressTracker, progressRepository);
        progressTracker.attach(historyRecorder);
        quizRepository = new QuizRepository(config.getDataDirectory());
        planRepository = new StudyPlanRepository(config.getDataDirectory());
        progressRestorer = new ProgressRestorer(progressTracker, historyRecorder, progressRepository,
                quizRepository, planRepository);
        flashcardService = new FlashcardService(llmClient, templates, parser, courseRepository, progressTracker);
        quizService = new QuizService(llmClient, templates, parser,
                quizRepository, retrieval, progressTracker);
        weakTopicAnalyzer = new WeakTopicAnalyzer(progressTracker, llmClient, templates, config.getWeakTopicMinResults());
        studyPlanGenerator = new StudyPlanGenerator(courseService, progressTracker, llmClient, templates, parser,
                planRepository, config.getWeakTopicMinResults());
        tools.registerTool(new SummarizeTool(courseService, summaryService));
        tools.registerTool(new AnswerTool(courseService, questionAnswerService));
        tools.registerTool(new QuizTool(courseService, quizService));
        tools.registerTool(new WeakTopicTool(courseService, weakTopicAnalyzer));
        tools.registerTool(new StudyPlanTool(courseService, studyPlanGenerator));
        tools.registerTool(new ProgressTool(courseService, progressTracker, config.getWeakTopicMinResults()));
        AgentPlanner planner = new AgentPlanner(llmClient, tools, templates, parser, courseService);
        agentController = new AgentController(planner, tools, new MemoryManager(new MemoryRepository(config.getDataDirectory())));
    }

    public Course createCourse(String name) {
        return courseService.createCourse(name);
    }

    public List<Course> listCourses() {
        return courseService.listCourses();
    }

    public Course getCourse(String courseId) {
        Course course = courseService.getCourse(courseId);
        progressRestorer.restore(course);
        return course;
    }

    public Material importMaterial(String courseId, String filePath) {
        return courseService.importMaterial(courseId, filePath);
    }

    public String summarize(String courseId, String materialId, String style) {
        Course course = getCourse(courseId);
        return summaryService.summarize(course, course.getMaterial(materialId), style);
    }

    public List<Concept> extractConcepts(String courseId, String materialId) {
        Course course = getCourse(courseId);
        return conceptService.extractConcepts(course, course.getMaterial(materialId));
    }

    public Answer askQuestion(String courseId, String question) {
        return questionAnswerService.answer(getCourse(courseId), question);
    }

    public List<Flashcard> generateFlashcards(String courseId, String materialId, int count) {
        Course course = getCourse(courseId);
        return flashcardService.generateCards(course, course.getMaterial(materialId), count);
    }

    public List<Flashcard> getCardsToReview(String courseId) {
        return flashcardService.getCardsToReview(getCourse(courseId));
    }

    public void reviewCard(String courseId, String cardId, boolean remembered) {
        Course course = getCourse(courseId);
        flashcardService.review(course, course.getFlashcard(cardId), remembered);
    }

    public Quiz createQuiz(String courseId, String topic, int count, Difficulty difficulty, List<QuestionType> types) {
        return quizService.createQuiz(getCourse(courseId), topic, count, difficulty, types);
    }

    public DifficultySuggestion suggestDifficulty(String courseId, String topic) {
        getCourse(courseId);
        return quizService.suggestDifficulty(courseId, topic);
    }

    public Quiz getQuiz(String courseId, String quizId) {
        getCourse(courseId);
        return quizService.getQuiz(courseId, quizId);
    }

    public List<Quiz> listQuizzes(String courseId) {
        getCourse(courseId);
        return quizService.listQuizzes(courseId);
    }

    public QuizAttempt startAttempt(String courseId, String quizId) {
        getCourse(courseId);
        return quizService.startAttempt(courseId, quizId);
    }

    public QuizAttempt getAttempt(String courseId, String attemptId) {
        getCourse(courseId);
        return quizService.getAttempt(courseId, attemptId);
    }

    public List<QuizAttempt> listAttempts(String courseId) {
        getCourse(courseId);
        return quizService.listAttempts(courseId);
    }

    public QuizAttempt submitAttempt(String courseId, String attemptId, Map<String, String> answers) {
        getCourse(courseId);
        return quizService.submitAttempt(courseId, attemptId, answers);
    }

    public QuizAttempt retryPendingGrading(String courseId, String attemptId) {
        getCourse(courseId);
        return quizService.retryPendingGrading(courseId, attemptId);
    }

    public ShortAnswerQuestion getPendingQuestion(String courseId, String attemptId, String questionId) {
        getCourse(courseId);
        return quizService.getPendingQuestion(courseId, attemptId, questionId);
    }

    public QuizAttempt selfGrade(String courseId, String attemptId, String questionId, boolean correct) {
        getCourse(courseId);
        return quizService.selfGrade(courseId, attemptId, questionId, correct);
    }

    public WeakTopicReport getWeakTopics(String courseId) {
        getCourse(courseId);
        return weakTopicAnalyzer.analyze(courseId);
    }

    public StudyPlan createStudyPlan(String courseId, LocalDate examDate, int hoursPerDay) {
        getCourse(courseId);
        return studyPlanGenerator.generate(courseId, examDate, hoursPerDay);
    }

    public StudyPlan getStudyPlan(String courseId, String planId) {
        getCourse(courseId);
        return studyPlanGenerator.getPlan(courseId, planId);
    }

    public List<StudyPlan> listStudyPlans(String courseId) {
        getCourse(courseId);
        return studyPlanGenerator.listPlans(courseId);
    }

    public void completeTask(String courseId, String planId, String taskId) {
        getCourse(courseId);
        studyPlanGenerator.markTaskDone(courseId, planId, taskId);
    }

    public AgentResult runAgent(String courseId, String sessionId, String request) {
        getCourse(courseId);
        return agentController.handleRequest(courseId, sessionId, request);
    }

    public ProgressSummary getProgress(String courseId) {
        getCourse(courseId);
        return progressTracker.getSummary(courseId);
    }

    public List<StudyEvent> getHistory(String courseId) {
        getCourse(courseId);
        return historyRecorder.getHistory(courseId);
    }

    // Observer refreshes read memory only; recovery belongs to the course operation.
    public ProgressSummary getProgressSnapshot(String courseId) {
        return progressTracker.getSummary(courseId);
    }

    public List<StudyEvent> getHistorySnapshot(String courseId) {
        return historyRecorder.getHistory(courseId);
    }

    public String getStorageWarnings() {
        // Files skipped while listing saved work go into the same notice log as progress recovery.
        addSkippedFileWarnings(courseRepository.getSkippedFiles());
        addSkippedFileWarnings(quizRepository.getSkippedFiles());
        addSkippedFileWarnings(planRepository.getSkippedFiles());
        return progressRepository.getRecoveryWarning();
    }

    private void addSkippedFileWarnings(List<String> files) {
        for (String file : files) {
            progressRepository.addWarning("Skipped unreadable saved file " + file + ". The file was not changed.");
        }
    }

    public void observeProgress(Observer observer) {
        progressTracker.attach(observer);
    }
}
