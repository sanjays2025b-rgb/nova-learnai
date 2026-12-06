package com.capilearnai.learning.domain;

import com.capilearnai.learning.domain.ModuleProgressPolicy.ModuleInput;
import com.capilearnai.learning.domain.ModuleProgressPolicy.ModuleState;
import com.capilearnai.learning.domain.ModuleProgressPolicy.ModuleStatus;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ModuleProgressPolicyTest {

    /**
     * Module 1: baseline quizzes 1, 2. Module 2: checkpoint 5 + this student's special 6 (+ special 7 when SLOW).
     * Module 3: checkpoint 10. Each module only sees the submitted ids that belong to it, as LearnerState builds them.
     */
    private static List<ModuleInput> course(Set<Long> submitted, Set<Long> module2Quizzes) {
        return List.of(
                new ModuleInput(1, Set.of(1L, 2L), only(submitted, Set.of(1L, 2L))),
                new ModuleInput(2, module2Quizzes, only(submitted, module2Quizzes)),
                new ModuleInput(3, Set.of(10L), only(submitted, Set.of(10L))));
    }

    private static Set<Long> only(Set<Long> submitted, Set<Long> ids) {
        Set<Long> out = new HashSet<>(submitted);
        out.retainAll(ids);
        return out;
    }

    private static ModuleStatus status(List<ModuleState> states, int position) {
        return states.stream().filter(s -> s.position() == position).findFirst().orElseThrow().status();
    }

    @Test
    void onlyModuleOneIsOpenBeforeClassification() {
        List<ModuleState> states = ModuleProgressPolicy.evaluate(course(Set.of(1L), Set.of(5L)), LearnerTier.UNCLASSIFIED);
        assertThat(status(states, 1)).isEqualTo(ModuleStatus.IN_PROGRESS);
        assertThat(status(states, 2)).isEqualTo(ModuleStatus.LOCKED);
        assertThat(status(states, 3)).isEqualTo(ModuleStatus.LOCKED);
    }

    @Test
    void completingBaselineUnlocksModuleTwoOnly() {
        List<ModuleState> states = ModuleProgressPolicy.evaluate(course(Set.of(1L, 2L), Set.of(5L)), LearnerTier.AVERAGE);
        assertThat(status(states, 1)).isEqualTo(ModuleStatus.COMPLETED);
        assertThat(status(states, 2)).isEqualTo(ModuleStatus.AVAILABLE);
        assertThat(status(states, 3)).isEqualTo(ModuleStatus.LOCKED);
    }

    @Test
    void moduleCompletesOnlyWhenEveryAssignedQuizIncludingSpecialsIsDone() {
        Set<Long> m2 = Set.of(5L, 6L, 7L);
        List<ModuleState> partial = ModuleProgressPolicy.evaluate(course(Set.of(1L, 2L, 5L, 6L), m2), LearnerTier.SLOW);
        assertThat(status(partial, 2)).isEqualTo(ModuleStatus.IN_PROGRESS);
        assertThat(status(partial, 3)).isEqualTo(ModuleStatus.LOCKED);

        List<ModuleState> done = ModuleProgressPolicy.evaluate(course(Set.of(1L, 2L, 5L, 6L, 7L), m2), LearnerTier.SLOW);
        assertThat(status(done, 2)).isEqualTo(ModuleStatus.COMPLETED);
        assertThat(status(done, 3)).isEqualTo(ModuleStatus.AVAILABLE);
        assertThat(done.get(1).assignedQuizzes()).isEqualTo(3);
        assertThat(done.get(1).submittedAssignedQuizzes()).isEqualTo(3);
    }

    @Test
    void moduleWithoutQuizzesIsNeverCompleteSoTheNextStaysLocked() {
        List<ModuleState> states = ModuleProgressPolicy.evaluate(course(Set.of(1L, 2L), Set.of()), LearnerTier.TOP);
        assertThat(status(states, 2)).isEqualTo(ModuleStatus.AVAILABLE);
        assertThat(status(states, 3)).isEqualTo(ModuleStatus.LOCKED);
    }

    @Test
    void startedModuleStaysUnlockedWhenEarlierModuleGainsNewQuizzes() {
        // Module 2 done (5, 6), module 3 started (10). A tier change adds special 7 to module 2:
        // module 2 is back in progress but module 3 must remain accessible.
        List<ModuleState> states = ModuleProgressPolicy.evaluate(course(Set.of(1L, 2L, 5L, 6L, 10L), Set.of(5L, 6L, 7L)), LearnerTier.SLOW);
        assertThat(status(states, 2)).isEqualTo(ModuleStatus.IN_PROGRESS);
        assertThat(status(states, 3)).isEqualTo(ModuleStatus.COMPLETED);
    }

    @Test
    void moduleTwoStaysOpenForClassifiedLearnerWhenTeacherAddsModuleOneQuiz() {
        List<ModuleInput> modules = List.of(
                new ModuleInput(1, Set.of(1L, 2L, 3L), Set.of(1L, 2L)),
                new ModuleInput(2, Set.of(5L), Set.of()));
        List<ModuleState> states = ModuleProgressPolicy.evaluate(modules, LearnerTier.AVERAGE);
        assertThat(status(states, 1)).isEqualTo(ModuleStatus.IN_PROGRESS);
        assertThat(status(states, 2)).isEqualTo(ModuleStatus.AVAILABLE);
    }

    @Test
    void untouchedLaterModuleRelocksIfPreviousBecomesIncomplete() {
        List<ModuleState> states = ModuleProgressPolicy.evaluate(course(Set.of(1L, 2L, 5L, 6L), Set.of(5L, 6L, 7L)), LearnerTier.SLOW);
        assertThat(status(states, 2)).isEqualTo(ModuleStatus.IN_PROGRESS);
        assertThat(status(states, 3)).isEqualTo(ModuleStatus.LOCKED);
    }
}
