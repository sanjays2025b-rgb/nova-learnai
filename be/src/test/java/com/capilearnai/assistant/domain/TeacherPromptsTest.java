package com.capilearnai.assistant.domain;

import com.capilearnai.learning.domain.LearnerTier;
import com.capilearnai.learning.domain.TopicAnalytics.Mastery;
import com.capilearnai.teacher.TeacherDtos.ClassTopic;
import com.capilearnai.teacher.TeacherDtos.CourseMarks;
import com.capilearnai.teacher.TeacherDtos.Gradebook;
import com.capilearnai.teacher.TeacherDtos.GradebookRow;
import com.capilearnai.teacher.TeacherDtos.GradebookStats;
import com.capilearnai.teacher.TeacherDtos.MarksOverview;
import com.capilearnai.teacher.TeacherDtos.QuestionStat;
import com.capilearnai.teacher.TeacherDtos.QuizStat;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TeacherPromptsTest {

    private static GradebookRow row(long id, String name, LearnerTier tier, String pct, Integer rank, List<String> weak) {
        return new GradebookRow(id, name, name.toLowerCase(), tier, pct == null ? null : new BigDecimal(pct), 10, pct == null ? 0 : 20,
                rank, Map.of(), List.of(), 0, 0, null, 2, 1, weak, "2026-12-05T10:15:00", "2026-11-01T09:00:00");
    }

    private static Map<String, Long> tiers(long top, long avg, long slow, long un) {
        Map<String, Long> m = new LinkedHashMap<>();
        m.put("UNCLASSIFIED", un);
        m.put("TOP", top);
        m.put("AVERAGE", avg);
        m.put("SLOW", slow);
        return m;
    }

    private static Gradebook python(List<GradebookRow> rows) {
        return new Gradebook(1L, "Python Basics", "PY101", true,
                new GradebookStats(rows.size(), tiers(1, 1, 1, 0), new BigDecimal("61.50"), new BigDecimal("60"), 7, List.of()),
                List.of(), rows,
                List.of(new QuizStat(11L, "Loops quiz", 1, 3, 1, new BigDecimal("58.33"), new BigDecimal("25"), new BigDecimal("100"),
                        List.of(new QuestionStat(5L, "What does range(3) produce?", "Loops", 3, 1, new BigDecimal("33.33")))),
                        new QuizStat(12L, "Functions quiz", 2, 0, 4, null, null, null, List.of())),
                List.of(new ClassTopic(1L, "Loops", 1, 4, 12, new BigDecimal("33.33"), Mastery.WEAK, 2),
                        new ClassTopic(2L, "Variables", 1, 10, 12, new BigDecimal("83.33"), Mastery.STRONG, 0)));
    }

    private final List<GradebookRow> rows = List.of(
            row(1, "Asha Rao", LearnerTier.TOP, "88", 1, List.of()),
            row(2, "Ravi Kumar", LearnerTier.AVERAGE, "61.5", 2, List.of("Loops")),
            row(3, "Meena Das", LearnerTier.SLOW, "35", 3, List.of("Loops", "Functions")),
            row(4, "Kiran P", LearnerTier.UNCLASSIFIED, null, null, List.of()));

    private final MarksOverview overview = new MarksOverview(List.of(
            new CourseMarks(1L, "PY101", "Python Basics", true, 4, tiers(1, 1, 1, 1), new BigDecimal("61.50"), 7, "2026-12-05T10:15:00"),
            new CourseMarks(2L, "CH9", "Chemistry", false, 0, tiers(0, 0, 0, 0), null, 0, null)), 4, new BigDecimal("61.5"));

    @Test
    void classDataListsTheOpenCourseStudentByStudentFromTheRealNumbers() {
        String data = TeacherPrompts.classData(overview, python(rows), List.of());
        assertThat(data)
                .contains("students in total: 4, average mark across all courses: 61.5%")
                .contains("PY101 \"Python Basics\": 4 students, class average 61.5%, levels 1 Top, 1 Average, 1 Slow, 1 not classified")
                .contains("CH9 \"Chemistry\" (not published yet): 0 students, class average n/a, levels none yet")
                .contains("COURSE THE TEACHER HAS OPEN")
                .contains("#1 Asha Rao: 88%, Top, 2 quizzes, 1 modules done, last active 2026-12-05")
                .contains("#3 Meena Das: 35%, Slow, 2 quizzes, 1 modules done, weak: Loops, Functions")
                .contains("- Kiran P: no answers yet, not classified")
                .contains("Weakest topics across the class: Loops (module 1, 33.33% correct, weak for 2 student(s)); Variables")
                .contains("Quiz \"Loops quiz\" (module 1): 3 submitted, 1 not yet, average 58.33%, range 25% to 100%, most missed question: \"What does range(3) produce?\" (33.33% correct)")
                .contains("Quiz \"Functions quiz\" (module 2): 0 submitted, 4 not yet\n");
    }

    @Test
    void otherCoursesAreSummarisedWithTheirBestAndWeakestStudents() {
        List<GradebookRow> many = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            many.add(row(i, "Student " + i, LearnerTier.AVERAGE, String.valueOf(100 - i * 7), i, List.of()));
        }
        String data = TeacherPrompts.classData(overview, null, List.of(python(many)));
        assertThat(data).doesNotContain("COURSE THE TEACHER HAS OPEN")
                .contains("Top students:\n  #1 Student 1: 93%").contains("#3 Student 3: 79%")
                .contains("Students with the lowest marks:\n  #10 Student 10: 30%")
                .doesNotContain("Student 5:");
    }

    @Test
    void systemPromptForbidsMadeUpNumbersAndAddsVoiceMode() {
        String typed = TeacherPrompts.system("Mrs Iyer", false);
        assertThat(typed).contains("NOVA").contains("Mrs Iyer").contains("ONLY")
                .contains("Never invent or estimate a number or a name").contains("80% or more").doesNotContain("VOICE MODE");
        assertThat(TeacherPrompts.system("Mrs Iyer", true)).contains("VOICE MODE");
    }
}
