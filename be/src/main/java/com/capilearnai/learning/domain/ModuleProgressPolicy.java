package com.capilearnai.learning.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Computes the status of each module for a learner.
 *
 * Rules
 * - Module 1 is always open.
 * - Modules 2 to 5 require classification (every published Module 1 quiz submitted).
 * - Module k unlocks when module k-1 is COMPLETED. Once a learner has submitted any quiz in a
 *   module it stays open, so a later tier change never takes away a module already started.
 * - A module is COMPLETED when it has at least one quiz assigned to the learner (published
 *   teacher quizzes plus the learner's own special quizzes) and all of them are submitted.
 */
public final class ModuleProgressPolicy {

    public enum ModuleStatus { LOCKED, AVAILABLE, IN_PROGRESS, COMPLETED }

    /**
     * @param assignedQuizIds  quizzes the learner must take in this module
     * @param submittedQuizIds quizzes in this module the learner has submitted (may include quizzes
     *                         no longer assigned, e.g. unpublished later)
     */
    public record ModuleInput(int position, Set<Long> assignedQuizIds, Set<Long> submittedQuizIds) {
    }

    public record ModuleState(int position, ModuleStatus status, int assignedQuizzes, int submittedAssignedQuizzes) {
        public boolean unlocked() {
            return status != ModuleStatus.LOCKED;
        }
    }

    private ModuleProgressPolicy() {
    }

    public static List<ModuleState> evaluate(List<ModuleInput> modules, LearnerTier tier) {
        List<ModuleInput> ordered = new ArrayList<>(modules);
        ordered.sort(Comparator.comparingInt(ModuleInput::position));

        List<ModuleState> result = new ArrayList<>();
        boolean previousCompleted = true;
        for (ModuleInput module : ordered) {
            int assigned = module.assignedQuizIds().size();
            int submitted = 0;
            for (Long id : module.assignedQuizIds()) {
                if (module.submittedQuizIds().contains(id)) {
                    submitted++;
                }
            }
            boolean anySubmitted = !module.submittedQuizIds().isEmpty();

            boolean unlocked;
            if (module.position() == 1) {
                unlocked = true;
            } else if (tier == LearnerTier.UNCLASSIFIED) {
                unlocked = false;
            } else if (module.position() == 2) {
                // Classification is the gate for Module 2. A Module 1 quiz the teacher adds later
                // must not lock classified learners out again.
                unlocked = true;
            } else {
                unlocked = previousCompleted || anySubmitted;
            }

            ModuleStatus status;
            if (!unlocked) {
                status = ModuleStatus.LOCKED;
            } else if (assigned > 0 && submitted == assigned) {
                status = ModuleStatus.COMPLETED;
            } else if (submitted > 0 || anySubmitted) {
                status = ModuleStatus.IN_PROGRESS;
            } else {
                status = ModuleStatus.AVAILABLE;
            }
            result.add(new ModuleState(module.position(), status, assigned, submitted));
            previousCompleted = status == ModuleStatus.COMPLETED;
        }
        return result;
    }
}
