package com.capilearnai.course;

import com.capilearnai.learning.domain.Difficulty;
import com.capilearnai.learning.domain.QuestionKind;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Entity
@Table(name = "questions")
public class Question {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "quiz_id", nullable = false)
    private Quiz quiz;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "topic_id", nullable = false)
    private Topic topic;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String prompt;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String explanation;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Difficulty difficulty;

    @Column(nullable = false)
    private int position;

    @OneToMany(mappedBy = "question", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("position ASC")
    private List<AnswerOption> options = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private QuestionKind kind = QuestionKind.CHOICE;

    @Column(name = "starter_code", columnDefinition = "TEXT")
    private String starterCode;

    @OneToMany(mappedBy = "question", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("position ASC")
    private List<QuestionTest> tests = new ArrayList<>();

    /** A test of a coding question, before it is saved. */
    public record TestCase(String label, String code) {
    }

    protected Question() {
    }

    /**
     * @param optionLabels answer texts in display order
     * @param correctIndex index of the correct option in {@code optionLabels}
     */
    public Question(Topic topic, String prompt, String explanation, Difficulty difficulty,
                    List<String> optionLabels, int correctIndex) {
        if (correctIndex < 0 || correctIndex >= optionLabels.size()) {
            throw new IllegalArgumentException("correctIndex out of range");
        }
        this.topic = topic;
        this.prompt = prompt;
        this.explanation = explanation;
        this.difficulty = difficulty;
        for (int i = 0; i < optionLabels.size(); i++) {
            options.add(new AnswerOption(this, optionLabels.get(i), i == correctIndex, i + 1));
        }
    }

    /** A Python coding question: students write code that must pass every test. */
    public static Question code(Topic topic, String prompt, String explanation, Difficulty difficulty, String starterCode,
                                List<TestCase> testCases) {
        if (testCases == null || testCases.isEmpty()) {
            throw new IllegalArgumentException("a coding question needs at least one test");
        }
        Question q = new Question();
        q.topic = topic;
        q.prompt = prompt;
        q.explanation = explanation;
        q.difficulty = difficulty;
        q.kind = QuestionKind.CODE;
        q.starterCode = starterCode == null ? "" : starterCode;
        for (int i = 0; i < testCases.size(); i++) {
            q.tests.add(new QuestionTest(q, i + 1, testCases.get(i).label(), testCases.get(i).code()));
        }
        return q;
    }

    public boolean isCode() {
        return kind == QuestionKind.CODE;
    }

    void attachTo(Quiz quiz, int position) {
        this.quiz = quiz;
        this.position = position;
    }

    public Optional<AnswerOption> correctOption() {
        return options.stream().filter(AnswerOption::isCorrect).findFirst();
    }

    public Long getId() {
        return id;
    }

    public Quiz getQuiz() {
        return quiz;
    }

    public Topic getTopic() {
        return topic;
    }

    public String getPrompt() {
        return prompt;
    }

    public String getExplanation() {
        return explanation;
    }

    public Difficulty getDifficulty() {
        return difficulty;
    }

    public int getPosition() {
        return position;
    }

    public List<AnswerOption> getOptions() {
        return options;
    }

    public QuestionKind getKind() {
        return kind;
    }

    public String getStarterCode() {
        return starterCode;
    }

    public List<QuestionTest> getTests() {
        return tests;
    }
}
