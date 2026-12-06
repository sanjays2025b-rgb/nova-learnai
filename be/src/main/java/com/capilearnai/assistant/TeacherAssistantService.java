package com.capilearnai.assistant;

import com.capilearnai.ai.llm.LlmClient.ChatMessage;
import com.capilearnai.assistant.AssistantDtos.TeacherChatRequest;
import com.capilearnai.assistant.AssistantDtos.TeacherTurn;
import com.capilearnai.assistant.domain.ChatPrompts;
import com.capilearnai.assistant.domain.TeacherPrompts;
import com.capilearnai.teacher.TeacherDtos.CourseMarks;
import com.capilearnai.teacher.TeacherDtos.Gradebook;
import com.capilearnai.teacher.TeacherDtos.MarksOverview;
import com.capilearnai.teacher.TeacherInsightsService;
import com.capilearnai.user.User;
import com.capilearnai.user.UserRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Builds the prompt for the teacher's NOVA assistant from the teacher's own marks data (the same numbers as the
 * Marks portal). Teacher chats are not stored: the browser keeps them and sends the recent turns.
 */
@Service
public class TeacherAssistantService {

    static final int MAX_HISTORY_TURNS = 12;
    /** Other courses (besides the one open) given in detail, most recently active first. */
    static final int MAX_OTHER_COURSES = 6;

    private final TeacherInsightsService insights;
    private final UserRepository users;

    public TeacherAssistantService(TeacherInsightsService insights, UserRepository users) {
        this.insights = insights;
        this.users = users;
    }

    /** Throws 404 if {@code request.courseId()} is not one of this teacher's courses. */
    public List<ChatMessage> prompt(Long teacherId, TeacherChatRequest request) {
        MarksOverview overview = insights.overview(teacherId);
        Gradebook focus = request.courseId() == null ? null : insights.gradebook(teacherId, request.courseId());
        List<Gradebook> others = overview.courses().stream()
                .filter(c -> !Objects.equals(c.courseId(), request.courseId()))
                .sorted(Comparator.comparing(CourseMarks::lastActivityAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(MAX_OTHER_COURSES)
                .map(c -> insights.gradebook(teacherId, c.courseId()))
                .toList();
        String name = users.findById(teacherId).map(User::getFullName).orElse("");

        List<ChatMessage> prompt = new ArrayList<>();
        prompt.add(new ChatMessage("system", TeacherPrompts.system(name, request.voiceMode())));
        prompt.add(new ChatMessage("system", TeacherPrompts.classData(overview, focus, others)));
        prompt.addAll(history(request.history()));
        prompt.add(new ChatMessage("user", request.message().strip()));
        return prompt;
    }

    /** The most recent turns, trimmed, starting with a teacher message. */
    static List<ChatMessage> history(List<TeacherTurn> turns) {
        if (turns == null || turns.isEmpty()) {
            return List.of();
        }
        List<TeacherTurn> recent = turns.subList(Math.max(0, turns.size() - MAX_HISTORY_TURNS), turns.size());
        List<ChatMessage> out = new ArrayList<>();
        for (TeacherTurn t : recent) {
            if (out.isEmpty() && !"user".equals(t.role())) {
                continue;
            }
            String text = ChatPrompts.trimTurn(t.content());
            if (!text.isEmpty()) {
                out.add(new ChatMessage(t.role(), text));
            }
        }
        return out;
    }
}
