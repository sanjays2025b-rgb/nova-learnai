package com.capilearnai.learning.persistence;

import com.capilearnai.course.AnswerOption;
import com.capilearnai.course.Question;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "attempt_answers")
public class AttemptAnswer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "attempt_id", nullable = false)
    private QuizAttempt attempt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "question_id", nullable = false)
    private Question question;

    /** The chosen option of a multiple-choice question; null for a coding question. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "selected_option_id")
    private AnswerOption selectedOption;

    /** A coding question's submitted code and how many of its tests passed; null for multiple choice. */
    @Column(columnDefinition = "TEXT")
    private String code;

    @Column(name = "tests_passed")
    private Integer testsPassed;

    @Column(name = "tests_total")
    private Integer testsTotal;

    @Column(name = "is_correct", nullable = false)
    private boolean correct;

    protected AttemptAnswer() {
    }

    public AttemptAnswer(Question question, AnswerOption selectedOption, boolean correct) {
        this.question = question;
        this.selectedOption = selectedOption;
        this.correct = correct;
    }

    public static AttemptAnswer code(Question question, String code, int testsPassed, int testsTotal, boolean correct) {
        AttemptAnswer a = new AttemptAnswer(question, null, correct);
        a.code = code;
        a.testsPassed = testsPassed;
        a.testsTotal = testsTotal;
        return a;
    }

    void attachTo(QuizAttempt attempt) {
        this.attempt = attempt;
    }

    public Long getId() {
        return id;
    }

    public QuizAttempt getAttempt() {
        return attempt;
    }

    public Question getQuestion() {
        return question;
    }

    public AnswerOption getSelectedOption() {
        return selectedOption;
    }

    public boolean isCorrect() {
        return correct;
    }

    public String getCode() {
        return code;
    }

    public Integer getTestsPassed() {
        return testsPassed;
    }

    public Integer getTestsTotal() {
        return testsTotal;
    }

    /** A short description of what was answered, for reviews and AI prompts. */
    public String answerText() {
        if (selectedOption != null) {
            return selectedOption.getLabel();
        }
        return "Python code that passed " + (testsPassed == null ? 0 : testsPassed) + " of "
                + (testsTotal == null ? 0 : testsTotal) + " tests";
    }
}
