package com.capilearnai.learning.persistence;

import com.capilearnai.course.CourseModule;
import com.capilearnai.learning.domain.LearnerTier;
import com.capilearnai.learning.domain.PersonalizationStatus;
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

/**
 * AI-adapted study notes for one student and one module (modules 2-5).
 * Remembers the tier and the material fingerprint it was generated for, so it can be refreshed
 * when the student's level or the teacher's material changes.
 */
@Entity
@Table(name = "personalized_modules")
public class PersonalizedModule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "enrollment_id", nullable = false)
    private Enrollment enrollment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "module_id", nullable = false)
    private CourseModule module;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LearnerTier tier;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PersonalizationStatus status;

    @Column(columnDefinition = "MEDIUMTEXT")
    private String content;

    @Column(length = 500)
    private String error;

    @Column(name = "source_hash", nullable = false, length = 64)
    private String sourceHash;

    @Column(length = 120)
    private String model;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "generated_at")
    private Instant generatedAt;

    @Version
    @Column(nullable = false)
    private long version;

    protected PersonalizedModule() {
    }

    public PersonalizedModule(Enrollment enrollment, CourseModule module, LearnerTier tier, String sourceHash) {
        this.enrollment = enrollment;
        this.module = module;
        this.tier = tier;
        this.sourceHash = sourceHash;
        this.status = PersonalizationStatus.PENDING;
        this.requestedAt = Instant.now();
    }

    /** Queues a new generation for the given tier and material fingerprint. Keeps the previous notes until replaced. */
    public void requestRegeneration(LearnerTier tier, String sourceHash) {
        this.tier = tier;
        this.sourceHash = sourceHash;
        this.status = PersonalizationStatus.PENDING;
        this.error = null;
        this.requestedAt = Instant.now();
    }

    public void markGenerating() {
        this.status = PersonalizationStatus.GENERATING;
    }

    public void markReady(String content, String model) {
        this.status = PersonalizationStatus.READY;
        this.content = content;
        this.model = model;
        this.error = null;
        this.generatedAt = Instant.now();
    }

    /** Notes are ready but something secondary (e.g. the special quiz) could not be produced. */
    public void markReadyWithWarning(String content, String model, String warning) {
        markReady(content, model);
        this.error = warning == null ? null : (warning.length() > 500 ? warning.substring(0, 500) : warning);
    }

    public void markFailed(String error) {
        this.status = PersonalizationStatus.FAILED;
        this.error = error == null ? "Unknown error" : (error.length() > 500 ? error.substring(0, 500) : error);
    }

    /** True when the notes were made for a different tier or different teacher material. */
    public boolean isStale(LearnerTier currentTier, String currentHash) {
        return tier != currentTier || !sourceHash.equals(currentHash);
    }

    public Long getId() {
        return id;
    }

    public Enrollment getEnrollment() {
        return enrollment;
    }

    public CourseModule getModule() {
        return module;
    }

    public LearnerTier getTier() {
        return tier;
    }

    public PersonalizationStatus getStatus() {
        return status;
    }

    public String getContent() {
        return content;
    }

    public String getError() {
        return error;
    }

    public String getSourceHash() {
        return sourceHash;
    }

    public String getModel() {
        return model;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }

    public Instant getGeneratedAt() {
        return generatedAt;
    }
}
