package com.capilearnai.teacher;

import com.capilearnai.learning.domain.Difficulty;
import com.capilearnai.learning.domain.QuestionKind;
import com.capilearnai.teacher.TeacherDtos.QuestionInput;
import com.capilearnai.teacher.TeacherDtos.TestInput;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CodeQuestionValidationTest {

    private static List<String> problems(QuestionInput in) {
        List<String> problems = new ArrayList<>();
        TeacherQuizService.validateQuestion(1, in, problems);
        return problems;
    }

    @Test
    void codingQuestionNeedsATestButNoOptions() {
        QuestionInput ok = new QuestionInput("Functions", "Write add(a, b)", null, null, null, Difficulty.EASY,
                QuestionKind.CODE, "def add(a, b):\n    pass", List.of(new TestInput("adds", "assert add(2, 3) == 5")));
        assertThat(problems(ok)).isEmpty();

        QuestionInput noTests = new QuestionInput("Functions", "Write add(a, b)", null, null, null, Difficulty.EASY,
                QuestionKind.CODE, "", List.of());
        assertThat(problems(noTests)).singleElement().asString().contains("at least one test");
    }

    @Test
    void multipleChoiceStillNeedsOptionsAndAnAnswer() {
        assertThat(problems(new QuestionInput("T", "Q", List.of("a"), 0, null, Difficulty.EASY))).singleElement()
                .asString().contains("2 to 6 options");
        assertThat(problems(new QuestionInput("T", "Q", List.of("a", "b"), null, null, Difficulty.EASY))).singleElement()
                .asString().contains("mark one");
        assertThat(problems(new QuestionInput("T", "Q", List.of("a", "b"), 1, null, Difficulty.EASY))).isEmpty();
    }

    @Test
    void codeKeepsIndentationButDropsTrailingSpace() {
        assertThat(TeacherQuizService.stripTrailing("def f():\r\n    return 1\r\n\r\n  ")).isEqualTo("def f():\n    return 1");
    }
}
