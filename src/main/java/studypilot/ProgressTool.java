package studypilot;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ProgressTool implements Tool {
    private final CourseService courses;
    private final ProgressTracker tracker;
    private final int minResults;

    public ProgressTool(CourseService courses, ProgressTracker tracker) {
        this(courses, tracker, AppConfig.DEFAULT_WEAK_TOPIC_MIN_RESULTS);
    }

    ProgressTool(CourseService courses, ProgressTracker tracker, int minResults) {
        this.courses = courses;
        this.tracker = tracker;
        this.minResults = minResults;
    }

    public String getName() {
        return "progress";
    }

    public String getDescription() {
        return "Read this course's actual review, quiz, graded-answer and completed-task counts. "
                + "For an instructor handoff, call only progress with format=handoff. This draft already includes "
                + "the recorded counts and weak-topic ranking or insufficient-evidence explanation. It never sends messages.";
    }

    public String[] getRequiredArguments() {
        return new String[0];
    }

    public String[] getOptionalArguments() {
        return new String[] {"format"};
    }

    public ToolResult execute(Map<String, String> arguments) {
        String courseId = arguments.get("courseId");
        Course course = courses.getCourse(courseId);
        ProgressSummary summary = tracker.getSummary(courseId);
        Map<String, String> data = new HashMap<>();
        data.put("reviewsDone", Integer.toString(summary.getReviewsDone()));
        data.put("quizzesTaken", Integer.toString(summary.getQuizzesTaken()));
        data.put("gradedCount", Integer.toString(summary.getGradedCount()));
        data.put("correctCount", Integer.toString(summary.getCorrectCount()));
        data.put("tasksDone", Integer.toString(summary.getTasksDone()));
        String output = summary.toString();
        if ("handoff".equals(arguments.get("format"))) {
            output = instructorDraft(course, summary);
        }
        return new ToolResult(ResultStatus.OK, output, "", data);
    }

    private String instructorDraft(Course course, ProgressSummary summary) {
        StringBuilder text = new StringBuilder("Draft for the course instructor — " + course.getName() + "\n");
        text.append(summary).append("\n");
        List<ConceptStats> ranked = ProgressTracker.rankTopics(summary, minResults);
        if (ranked.isEmpty()) {
            text.append("No topic has at least " + minResults + " graded answers yet. Mastery is uncertain.\n");
            text.append("Suggested next step: choose a topic for a diagnostic quiz.");
        } else {
            text.append("Recorded practice, lowest accuracy first:\n");
            for (ConceptStats topic : ranked) {
                text.append("- " + topic.getConceptName() + ": " + topic.getCorrectCount()
                        + "/" + topic.getGradedCount() + " correct\n");
            }
            text.append("Only topics with at least " + minResults + " graded answers are listed. ");
            text.append("These practice results alone do not establish mastery.");
        }
        return text.toString();
    }
}
