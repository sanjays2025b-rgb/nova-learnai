package com.capilearnai.learning.persistence;

import com.capilearnai.course.Quiz;
import com.capilearnai.user.User;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** A graded quiz submission. At most one per student and quiz (enforced by a unique key). */
@Entity
@Table(name = "quiz_attempts")
public class QuizAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "enrollment_id", nullable = false)
    private Enrollment enrollment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private User student;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "quiz_id", nullable = false)
    private Quiz quiz;

    @Column(name = "correct_count", nullable = false)
    private int correctCount;

    @Column(name = "total_count", nullable = false)
    private int totalCount;

    @Column(name = "score_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal scorePercent;

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    @OneToMany(mappedBy = "attempt", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<AttemptAnswer> answers = new ArrayList<>();

    protected QuizAttempt() {
    }

    public QuizAttempt(Enrollment enrollment, User student, Quiz quiz, int correctCount, int totalCount,
                       BigDecimal scorePercent, Instant submittedAt) {
        this.enrollment = enrollment;
        this.student = student;
        this.quiz = quiz;
        this.correctCount = correctCount;
        this.totalCount = totalCount;
        this.scorePercent = scorePercent;
        this.submittedAt = submittedAt;
    }

    public void addAnswer(AttemptAnswer answer) {
        answer.attachTo(this);
        answers.add(answer);
    }

    public Long getId() {
        return id;
    }

    public Enrollment getEnrollment() {
        return enrollment;
    }

    public User getStudent() {
        return student;
    }

    public Quiz getQuiz() {
        return quiz;
    }

    public int getCorrectCount() {
        return correctCount;
    }

    public int getTotalCount() {
        return totalCount;
    }

    public BigDecimal getScorePercent() {
        return scorePercent;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public List<AttemptAnswer> getAnswers() {
        return answers;
    }
}
