package studypilot;

import java.util.HashMap;
import java.util.Map;

public class WeakTopicTool implements Tool {
    private final CourseService courses;
    private final WeakTopicAnalyzer analyzer;

    public WeakTopicTool(CourseService courses, WeakTopicAnalyzer analyzer) {
        this.courses = courses;
        this.analyzer = analyzer;
    }

    public String getName() {
        return "weakTopics";
    }

    public String getDescription() {
        return "Check the recorded results whenever the student asks about weak topics or what to focus on, even with empty history. "
                + "It applies the course threshold and offers a diagnostic if no topic qualifies. "
                + "For an instructor handoff use the complete progress draft instead.";
    }

    public String[] getRequiredArguments() {
        return new String[0];
    }

    public String[] getOptionalArguments() {
        return new String[0];
    }

    public ToolResult execute(Map<String, String> arguments) {
        String courseId = arguments.get("courseId");
        courses.getCourse(courseId);
        WeakTopicReport report = analyzer.analyze(courseId);
        if (report.getRankedTopics().isEmpty()) {
            return new ToolResult(ResultStatus.INSUFFICIENT_DATA, report.toString(),
                    "There is not enough graded data to identify a weak topic. Which topic would you like to study, or would you prefer a diagnostic quiz?");
        }
        ConceptStats topic = report.getRankedTopics().get(0);
        Map<String, String> data = new HashMap<>();
        data.put("topic", topic.getConceptName());
        data.put("accuracy", Double.toString(topic.getAccuracy()));
        data.put("gradedCount", Integer.toString(topic.getGradedCount()));
        return new ToolResult(ResultStatus.OK, report.toString(), "", data);
    }
}
