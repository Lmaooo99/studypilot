package studypilot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class QuizTool implements Tool {
    private final CourseService courses;
    private final QuizService quizzes;

    public QuizTool(CourseService courses, QuizService quizzes) {
        this.courses = courses;
        this.quizzes = quizzes;
    }

    public String getName() {
        return "quiz";
    }

    public String getDescription() {
        return "Generate and save a new practice quiz from imported course material. "
                + "For a new quiz on a known topic, call this tool even if no material is listed. It reports the saved count. "
                + "Use format=brief for short wording or short answer choices. On a revision, keep the earlier topic, count and types. "
                + "This tool cannot start, retrieve or grade a quiz attempt, set a timer or apply time extensions. "
                + "StudyPilot has no timer or accommodation settings. For an official time adjustment, "
                + "suggest contacting the instructor to confirm arrangements; never tell students they can apply it themselves. "
                + "count is 1-50 (default 6); difficulty defaults to the graded-history suggestion. "
                + "types is a CSV of multiple-choice,true-false,short-answer (default all three). count must be at least the number of types.";
    }

    public String[] getRequiredArguments() {
        return new String[] {"topic"};
    }

    public String[] getOptionalArguments() {
        return new String[] {"count", "difficulty", "types", "format"};
    }

    public ToolResult execute(Map<String, String> arguments) {
        Course course = courses.getCourse(arguments.get("courseId"));
        boolean brief = "brief".equals(arguments.get("format"));
        if (course.getChunks().isEmpty()) {
            if (brief) {
                return new ToolResult(ResultStatus.INSUFFICIENT_DATA,
                        "- I'll use short questions and short answer choices.\n- Questions saved: 0.\n"
                                + "- Quick practice: think of one example of this topic and explain it in one sentence.",
                        "- Import a short passage on the topic to generate the quiz.");
            }
            return new ToolResult(ResultStatus.INSUFFICIENT_DATA, "Questions saved: 0.",
                    "Please import course material before generating a quiz.");
        }
        String topic = arguments.get("topic");
        int count = Integer.parseInt(arguments.getOrDefault("count", "6"));
        Difficulty difficulty = quizzes.suggestDifficulty(course.getId(), topic).getLevel();
        if (arguments.containsKey("difficulty")) {
            difficulty = Difficulty.parse(arguments.get("difficulty"));
        }
        List<QuestionType> types = new ArrayList<>();
        for (String type : arguments.getOrDefault("types", "multiple-choice,true-false,short-answer").split(",", -1)) {
            types.add(QuestionType.parse(type));
        }
        Quiz quiz = quizzes.createQuiz(course, topic, count, difficulty, types, brief);
        Map<String, String> data = new HashMap<>();
        data.put("quizId", quiz.getId());
        data.put("topic", topic);
        data.put("count", Integer.toString(quiz.getQuestions().size()));
        return new ToolResult(ResultStatus.OK, "Requested " + count + " questions; generated "
                + quiz.getQuestions().size() + ".\n" + quiz.describe(), "", data);
    }
}
