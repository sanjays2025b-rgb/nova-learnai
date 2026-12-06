package com.capilearnai.learning.service;

import com.capilearnai.course.CourseModule;
import com.capilearnai.course.ModuleMaterial;
import com.capilearnai.course.Quiz;
import com.capilearnai.learning.domain.AdaptiveClassifier;
import com.capilearnai.learning.domain.LearnerTier;
import com.capilearnai.learning.domain.ModuleProgressPolicy;
import com.capilearnai.learning.domain.ModuleProgressPolicy.ModuleInput;
import com.capilearnai.learning.domain.ModuleProgressPolicy.ModuleState;
import com.capilearnai.learning.domain.ModuleProgressPolicy.ModuleStatus;
import com.capilearnai.learning.domain.QuizKind;
import com.capilearnai.learning.persistence.Enrollment;
import com.capilearnai.learning.persistence.PersonalizedModule;
import com.capilearnai.learning.persistence.QuizAttempt;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * In-memory view of one learner's position in one course: modules, the quizzes assigned to them
 * (published teacher quizzes plus their own special quizzes), submissions, materials and
 * personalised modules. Built once per request by {@link LearnerStateService} so every endpoint
 * applies the same rules.
 */
public final class LearnerState {

    private final Enrollment enrollment;
    private final List<CourseModule> modules;
    private final Map<Long, List<Quiz>> quizzesByModule = new LinkedHashMap<>();
    private final Map<Long, List<ModuleMaterial>> materialsByModule = new LinkedHashMap<>();
    private final Map<Long, PersonalizedModule> personalizedByModule = new HashMap<>();
    private final List<QuizAttempt> attempts;
    private final Map<Long, QuizAttempt> attemptByQuiz = new HashMap<>();
    private final Map<Integer, ModuleState> stateByPosition = new HashMap<>();
    private final Set<Long> baselineQuizIds = new HashSet<>();
    private final long correctAnswers;
    private final long answeredQuestions;
    private final int baselineSubmitted;

    /**
     * @param visibleQuizzes published teacher quizzes of the course and this learner's special quizzes
     */
    LearnerState(Enrollment enrollment, List<CourseModule> modules, List<Quiz> visibleQuizzes, List<ModuleMaterial> materials,
                 List<QuizAttempt> attempts, List<PersonalizedModule> personalized) {
        this.enrollment = enrollment;
        this.modules = List.copyOf(modules);
        this.attempts = List.copyOf(attempts);

        for (Quiz quiz : visibleQuizzes) {
            quizzesByModule.computeIfAbsent(quiz.getModule().getId(), k -> new ArrayList<>()).add(quiz);
            if (quiz.getKind() == QuizKind.BASELINE) {
                baselineQuizIds.add(quiz.getId());
            }
        }
        for (ModuleMaterial material : materials) {
            materialsByModule.computeIfAbsent(material.getModule().getId(), k -> new ArrayList<>()).add(material);
        }
        for (PersonalizedModule p : personalized) {
            personalizedByModule.put(p.getModule().getId(), p);
        }

        long correct = 0;
        long answered = 0;
        int baseline = 0;
        Map<Long, Set<Long>> submittedByModule = new HashMap<>();
        for (QuizAttempt attempt : attempts) {
            attemptByQuiz.put(attempt.getQuiz().getId(), attempt);
            correct += attempt.getCorrectCount();
            answered += attempt.getTotalCount();
            if (attempt.getQuiz().getKind() == QuizKind.BASELINE) {
                baseline++;
            }
            submittedByModule.computeIfAbsent(attempt.getQuiz().getModule().getId(), k -> new HashSet<>())
                    .add(attempt.getQuiz().getId());
        }
        this.correctAnswers = correct;
        this.answeredQuestions = answered;
        this.baselineSubmitted = baseline;

        List<ModuleInput> inputs = new ArrayList<>();
        for (CourseModule module : this.modules) {
            Set<Long> assigned = new HashSet<>();
            for (Quiz quiz : quizzesOf(module)) {
                assigned.add(quiz.getId());
            }
            inputs.add(new ModuleInput(module.getPosition(), assigned,
                    submittedByModule.getOrDefault(module.getId(), Set.of())));
        }
        for (ModuleState state : ModuleProgressPolicy.evaluate(inputs, enrollment.getTier())) {
            stateByPosition.put(state.position(), state);
        }
    }

    public Enrollment enrollment() {
        return enrollment;
    }

    public LearnerTier tier() {
        return enrollment.getTier();
    }

    public List<CourseModule> modules() {
        return modules;
    }

    public List<QuizAttempt> attempts() {
        return attempts;
    }

    public long correctAnswers() {
        return correctAnswers;
    }

    public long answeredQuestions() {
        return answeredQuestions;
    }

    public int quizzesSubmitted() {
        return attempts.size();
    }

    public int baselineSubmitted() {
        return baselineSubmitted;
    }

    /** Number of published Module 1 quizzes a learner must complete to be classified. */
    public int baselineRequired() {
        return baselineQuizIds.size();
    }

    public BigDecimal cumulativePercent() {
        return AdaptiveClassifier.percent(correctAnswers, answeredQuestions);
    }

    /**
     * Whether the baseline is complete counting an additional submitted quiz (or none).
     * Once a learner has been classified, they stay past the baseline even if the teacher later adds
     * another Module 1 quiz.
     */
    public boolean baselineCompleteWith(Long additionalQuizId) {
        if (enrollment.getClassifiedAt() != null) {
            return true;
        }
        if (baselineQuizIds.isEmpty()) {
            return false;
        }
        for (Long id : baselineQuizIds) {
            if (!attemptByQuiz.containsKey(id) && !id.equals(additionalQuizId)) {
                return false;
            }
        }
        return true;
    }

    public Optional<CourseModule> moduleAt(int position) {
        return modules.stream().filter(m -> m.getPosition() == position).findFirst();
    }

    public Optional<CourseModule> moduleById(Long id) {
        return modules.stream().filter(m -> m.getId().equals(id)).findFirst();
    }

    public ModuleState stateOf(CourseModule module) {
        return stateByPosition.get(module.getPosition());
    }

    public boolean isUnlocked(CourseModule module) {
        ModuleState state = stateOf(module);
        return state != null && state.unlocked();
    }

    /** Quizzes assigned to the learner in this module (published teacher quizzes + own special quizzes). */
    public List<Quiz> quizzesOf(CourseModule module) {
        return quizzesByModule.getOrDefault(module.getId(), Collections.emptyList());
    }

    public List<Quiz> pendingQuizzes(CourseModule module) {
        List<Quiz> pending = new ArrayList<>();
        for (Quiz quiz : quizzesOf(module)) {
            if (!attemptByQuiz.containsKey(quiz.getId())) {
                pending.add(quiz);
            }
        }
        return pending;
    }

    public List<ModuleMaterial> materialsOf(CourseModule module) {
        return materialsByModule.getOrDefault(module.getId(), Collections.emptyList());
    }

    public Optional<PersonalizedModule> personalizationOf(CourseModule module) {
        return Optional.ofNullable(personalizedByModule.get(module.getId()));
    }

    public Optional<QuizAttempt> attemptFor(Quiz quiz) {
        return Optional.ofNullable(attemptByQuiz.get(quiz.getId()));
    }

    /** Whether the learner may open and submit this quiz right now. */
    public boolean canAccess(Quiz quiz) {
        boolean assigned = quizzesOf(quiz.getModule()).stream().anyMatch(q -> q.getId().equals(quiz.getId()));
        return assigned && isUnlocked(quiz.getModule());
    }

    /** The earliest open module that is not completed, if any. */
    public Optional<CourseModule> currentModule() {
        for (CourseModule module : modules) {
            ModuleStatus status = stateOf(module).status();
            if (status == ModuleStatus.AVAILABLE || status == ModuleStatus.IN_PROGRESS) {
                return Optional.of(module);
            }
        }
        return Optional.empty();
    }
}
