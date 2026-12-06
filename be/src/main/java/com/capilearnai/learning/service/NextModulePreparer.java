package com.capilearnai.learning.service;

import com.capilearnai.learning.persistence.EnrollmentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Starts writing a student's personalised notes for the module they can open next as soon as a quiz submission is
 * saved, instead of waiting until they open it. This spreads AI work over time, so a class reaching a module together
 * finds most notes ready. Runs after the submission commits, in its own transaction: a problem here never affects the
 * submission, and is only logged (the module is prepared on open as before).
 */
@Component
public class NextModulePreparer {

    private static final Logger log = LoggerFactory.getLogger(NextModulePreparer.class);

    private final EnrollmentRepository enrollments;
    private final LearnerStateService learnerStates;
    private final PersonalizationService personalization;
    private final TransactionTemplate tx;

    public NextModulePreparer(EnrollmentRepository enrollments, LearnerStateService learnerStates,
                              PersonalizationService personalization, TransactionTemplate tx) {
        this.enrollments = enrollments;
        this.learnerStates = learnerStates;
        this.personalization = personalization;
        // After a commit the finished transaction is still bound to the thread; a new one must be forced.
        this.tx = new TransactionTemplate(tx.getTransactionManager());
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public void prepareAfterCommit(Long enrollmentId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            prepare(enrollmentId);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                prepare(enrollmentId);
            }
        });
    }

    void prepare(Long enrollmentId) {
        try {
            tx.executeWithoutResult(status -> enrollments.findById(enrollmentId).ifPresent(enrollment -> {
                LearnerState state = learnerStates.build(enrollment);
                state.currentModule()
                        .filter(PersonalizationService::isAdaptive)
                        .ifPresent(module -> personalization.ensureFresh(state, module));
            }));
        } catch (RuntimeException e) {
            log.warn("Could not start preparing the next module for enrollment {}: {}", enrollmentId, e.getMessage());
        }
    }
}
