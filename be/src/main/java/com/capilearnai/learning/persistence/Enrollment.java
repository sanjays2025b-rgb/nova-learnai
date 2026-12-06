package com.capilearnai.learning.persistence;

import com.capilearnai.course.Course;
import com.capilearnai.learning.domain.LearnerTier;
import com.capilearnai.user.User;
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
import jakarta.persistence.Version;

import java.time.Instant;

/** A student's membership in a course, holding their current adaptive classification. */
@Entity
@Table(name = "enrollments")
public class Enrollment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private User student;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LearnerTier tier;

    @Column(name = "enrolled_at", nullable = false)
    private Instant enrolledAt;

    @Column(name = "classified_at")
    private Instant classifiedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private long version;

    protected Enrollment() {
    }

    public Enrollment(User student, Course course) {
        Instant now = Instant.now();
        this.student = student;
        this.course = course;
        this.tier = LearnerTier.UNCLASSIFIED;
        this.enrolledAt = now;
        this.updatedAt = now;
    }

    /** Applies a new classification. Returns true when the tier actually changed. */
    public boolean applyTier(LearnerTier newTier, Instant at) {
        this.updatedAt = at;
        if (newTier == this.tier) {
            return false;
        }
        if (this.tier == LearnerTier.UNCLASSIFIED && newTier != LearnerTier.UNCLASSIFIED) {
            this.classifiedAt = at;
        }
        this.tier = newTier;
        return true;
    }

    public Long getId() {
        return id;
    }

    public User getStudent() {
        return student;
    }

    public Course getCourse() {
        return course;
    }

    public LearnerTier getTier() {
        return tier;
    }

    public Instant getEnrolledAt() {
        return enrolledAt;
    }

    public Instant getClassifiedAt() {
        return classifiedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public long getVersion() {
        return version;
    }
}
