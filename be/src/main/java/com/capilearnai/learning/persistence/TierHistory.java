package com.capilearnai.learning.persistence;

import com.capilearnai.learning.domain.LearnerTier;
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
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/** One classification change, recorded for the progress timeline and auditability. */
@Entity
@Table(name = "tier_history")
public class TierHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "enrollment_id", nullable = false)
    private Enrollment enrollment;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LearnerTier tier;

    @Column(name = "cumulative_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal cumulativePercent;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "attempt_id")
    private QuizAttempt attempt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected TierHistory() {
    }

    public TierHistory(Enrollment enrollment, LearnerTier tier, BigDecimal cumulativePercent, QuizAttempt attempt, Instant createdAt) {
        this.enrollment = enrollment;
        this.tier = tier;
        this.cumulativePercent = cumulativePercent;
        this.attempt = attempt;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public Enrollment getEnrollment() {
        return enrollment;
    }

    public LearnerTier getTier() {
        return tier;
    }

    public BigDecimal getCumulativePercent() {
        return cumulativePercent;
    }

    public QuizAttempt getAttempt() {
        return attempt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
