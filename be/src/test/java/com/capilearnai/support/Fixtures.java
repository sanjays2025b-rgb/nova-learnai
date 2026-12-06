package com.capilearnai.support;

import com.capilearnai.course.AnswerOption;
import com.capilearnai.course.Course;
import com.capilearnai.course.CourseModule;
import com.capilearnai.course.Question;
import com.capilearnai.course.Quiz;
import com.capilearnai.course.Topic;
import com.capilearnai.learning.domain.Difficulty;
import com.capilearnai.learning.domain.QuizKind;
import com.capilearnai.learning.domain.QuizOrigin;
import com.capilearnai.learning.persistence.Enrollment;
import com.capilearnai.user.Role;
import com.capilearnai.user.User;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;

/** Builds entities for unit tests through their real constructors; only database ids are set reflectively. */
public final class Fixtures {

    private Fixtures() {
    }

    public static User student(long id, String name) {
        User user = new User(name, name.toLowerCase(), "hash", Role.STUDENT);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    public static User teacher(long id, String name, String code) {
        User user = User.teacher(name, name.toLowerCase(), "hash", code);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    public static Course course(long id) {
        Course course = new Course(teacher(900 + id, "Teacher" + id, "T-ABC12" + id), "SUB" + id, "Course " + id, "Description");
        ReflectionTestUtils.setField(course, "id", id);
        return course;
    }

    public static CourseModule module(long id, Course course, int position) {
        CourseModule module = new CourseModule(course, position, "Module " + position, "Summary");
        ReflectionTestUtils.setField(module, "id", id);
        return module;
    }

    public static Topic topic(long id, CourseModule module, String name) {
        Topic topic = new Topic(module, name);
        ReflectionTestUtils.setField(topic, "id", id);
        return topic;
    }

    /** A published teacher quiz. */
    public static Quiz quiz(long id, CourseModule module, QuizKind kind) {
        Quiz quiz = Quiz.teacherDraft(module, kind, kind + " quiz " + id, QuizOrigin.TEACHER, (int) id);
        quiz.publish();
        ReflectionTestUtils.setField(quiz, "id", id);
        return quiz;
    }

    /** A published special quiz belonging to one enrollment. */
    public static Quiz special(long id, CourseModule module, Enrollment owner) {
        Quiz quiz = Quiz.special(module, owner, "Special quiz " + id, (int) id);
        ReflectionTestUtils.setField(quiz, "id", id);
        return quiz;
    }

    /**
     * Adds {@code count} questions to a quiz. Question ids are quizId*100 + n; option ids are
     * questionId*10 + 1..4, and option 1 is always correct.
     */
    public static List<Question> questions(Quiz quiz, Topic topic, int count) {
        List<Question> list = new ArrayList<>();
        for (int n = 1; n <= count; n++) {
            long questionId = quiz.getId() * 100 + n;
            Question q = new Question(topic, "Question " + questionId, "Because.", Difficulty.EASY,
                    List.of("Option 1", "Option 2", "Option 3", "Option 4"), 0);
            ReflectionTestUtils.setField(q, "id", questionId);
            for (AnswerOption option : q.getOptions()) {
                ReflectionTestUtils.setField(option, "id", questionId * 10 + option.getPosition());
            }
            list.add(q);
        }
        quiz.replaceQuestions(list);
        return list;
    }

    public static long correctOption(Question q) {
        return q.getId() * 10 + 1;
    }

    public static long wrongOption(Question q) {
        return q.getId() * 10 + 2;
    }

    public static Enrollment enrollment(long id, User student, Course course) {
        Enrollment e = new Enrollment(student, course);
        ReflectionTestUtils.setField(e, "id", id);
        return e;
    }
}
