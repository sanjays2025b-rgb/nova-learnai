package com.capilearnai.course;

import com.capilearnai.learning.domain.GenerationState;
import com.capilearnai.learning.domain.QuizKind;
import com.capilearnai.learning.domain.QuizOrigin;
import com.capilearnai.learning.domain.QuizStatus;
import com.capilearnai.learning.persistence.Enrollment;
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

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * A quiz in a module. Teacher quizzes (BASELINE in module 1, CHECKPOINT in modules 2-5) are shared by
 * every student once PUBLISHED. SPECIAL quizzes belong to one enrollment and are created by the AI.
 */
@Entity
@Table(name = "quizzes")
public class Quiz {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "module_id", nullable = false)
    private CourseModule module;

    /** Set only for SPECIAL quizzes: the student they were made for. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "enrollment_id")
    private Enrollment enrollment;

    @Column(nullable = false, length = 160)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private QuizKind kind;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private QuizStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private QuizOrigin origin;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private GenerationState generation;

    @Column(name = "generation_error", length = 500)
    private String generationError;

    @Column(nullable = false)
    private int position;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    @OneToMany(mappedBy = "quiz", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("position ASC")
    private List<Question> questions = new ArrayList<>();

    protected Quiz() {
    }

    /** A teacher quiz, starting as a draft. */
    public static Quiz teacherDraft(CourseModule module, QuizKind kind, String title, QuizOrigin origin, int position) {
        if (kind == QuizKind.SPECIAL) {
            throw new IllegalArgumentException("Teacher quizzes are BASELINE or CHECKPOINT");
        }
        Quiz q = new Quiz();
        q.module = module;
        q.kind = kind;
        q.title = title;
        q.origin = origin;
        q.status = QuizStatus.DRAFT;
        q.generation = GenerationState.NONE;
        q.position = position;
        q.createdAt = Instant.now();
        return q;
    }

    /** An AI special quiz for one student, published immediately. */
    public static Quiz special(CourseModule module, Enrollment enrollment, String title, int position) {
        Quiz q = new Quiz();
        q.module = module;
        q.enrollment = enrollment;
        q.kind = QuizKind.SPECIAL;
        q.title = title;
        q.origin = QuizOrigin.AI;
        q.status = QuizStatus.PUBLISHED;
        q.generation = GenerationState.NONE;
        q.position = position;
        q.createdAt = Instant.now();
        q.publishedAt = q.createdAt;
        return q;
    }

    public void replaceQuestions(List<Question> newQuestions) {
        questions.clear();
        int position = 1;
        for (Question question : newQuestions) {
            question.attachTo(this, position++);
            questions.add(question);
        }
    }

    public void rename(String title) {
        this.title = title;
    }

    public void publish() {
        this.status = QuizStatus.PUBLISHED;
        this.publishedAt = Instant.now();
    }

    public void unpublish() {
        this.status = QuizStatus.DRAFT;
        this.publishedAt = null;
    }

    public void startGeneration() {
        this.generation = GenerationState.GENERATING;
        this.generationError = null;
    }

    public void generationSucceeded() {
        this.generation = GenerationState.NONE;
        this.generationError = null;
    }

    public void generationFailed(String error) {
        this.generation = GenerationState.FAILED;
        this.generationError = error == null ? "Unknown error" : (error.length() > 500 ? error.substring(0, 500) : error);
    }

    public boolean isPublished() {
        return status == QuizStatus.PUBLISHED;
    }

    public boolean isTeacherQuiz() {
        return kind != QuizKind.SPECIAL;
    }

    public Long getId() {
        return id;
    }

    public CourseModule getModule() {
        return module;
    }

    public Enrollment getEnrollment() {
        return enrollment;
    }

    public String getTitle() {
        return title;
    }

    public QuizKind getKind() {
        return kind;
    }

    public QuizStatus getStatus() {
        return status;
    }

    public QuizOrigin getOrigin() {
        return origin;
    }

    public GenerationState getGeneration() {
        return generation;
    }

    public String getGenerationError() {
        return generationError;
    }

    public int getPosition() {
        return position;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public List<Question> getQuestions() {
        return questions;
    }
}
