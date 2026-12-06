package com.capilearnai.ai.domain;

import com.capilearnai.learning.domain.Difficulty;
import com.capilearnai.learning.domain.LearnerTier;

import java.math.BigDecimal;
import java.util.List;

/**
 * Prompt templates for content generation. Every prompt grounds the model in the teacher's
 * material and, for personalisation, in the student's real results; nothing else is invented.
 */
public final class AiPrompts {

    public record WeakTopic(String name, int correct, int total, BigDecimal percent) {
    }

    public record Mistake(String topic, String question, String correctAnswer) {
    }

    /** Facts about one learner used to adapt a module. All values come from the database. */
    public record LearnerProfile(LearnerTier tier, BigDecimal cumulativePercent, long correct, long answered,
                                 List<WeakTopic> weakTopics, List<String> strongTopics, List<Mistake> recentMistakes) {
        public LearnerProfile {
            weakTopics = List.copyOf(weakTopics);
            strongTopics = List.copyOf(strongTopics);
            recentMistakes = List.copyOf(recentMistakes);
        }
    }

    /** One AI special quiz to create for a learner. */
    public record SpecialQuizSpec(String title, int questionCount, Difficulty difficulty) {
    }

    private AiPrompts() {
    }

    // ------------------------------------------------------------------ quiz drafting (teacher)

    public static String quizSystem() {
        return """
                You are an expert assessment writer for a school learning platform.
                You write multiple-choice questions strictly from the course material you are given.
                Rules:
                - Every question must be answerable from the material. Do not test facts that are not in it.
                - Exactly four options per question, exactly one correct, all options plausible and distinct.
                - Do not use "all of the above" or "none of the above".
                - Give each question a short topic label (2-5 words) naming the concept it tests.
                - The explanation says why the correct answer is right, in one or two sentences.
                - Reply with JSON only, no prose, in this exact shape:
                {"questions":[{"topic":"...","prompt":"...","options":["...","...","...","..."],"correctIndex":0,"explanation":"...","difficulty":"EASY|MEDIUM|HARD"}]}
                """;
    }

    public static String teacherQuizUser(String courseTitle, String moduleTitle, String material, int count, String focus) {
        return "Course: " + courseTitle + "\nModule: " + moduleTitle + "\n\n"
                + "=== COURSE MATERIAL ===\n" + material + "\n=== END OF MATERIAL ===\n\n"
                + "Write exactly " + count + " questions covering the most important ideas of this module, "
                + "with a balanced mix of EASY, MEDIUM and HARD questions."
                + (focus == null || focus.isBlank() ? "" : "\nTeacher's instructions: " + focus.strip());
    }

    public static String specialQuizUser(String moduleTitle, String material, SpecialQuizSpec spec, LearnerProfile learner) {
        StringBuilder sb = new StringBuilder();
        sb.append("Module: ").append(moduleTitle).append("\n\n=== COURSE MATERIAL ===\n").append(material)
          .append("\n=== END OF MATERIAL ===\n\n");
        sb.append("This quiz is for one student whose level is ").append(levelName(learner.tier())).append(".\n");
        if (!learner.weakTopics().isEmpty()) {
            sb.append("Their weak topics so far: ");
            sb.append(String.join(", ", learner.weakTopics().stream().map(WeakTopic::name).toList())).append(".\n");
            sb.append("Where the material allows, give at least half of the questions to concepts related to these weak topics.\n");
        }
        sb.append("Write exactly ").append(spec.questionCount()).append(" questions, all of difficulty ")
          .append(spec.difficulty()).append(". ").append(difficultyGuide(spec.difficulty()));
        return sb.toString();
    }

    static String difficultyGuide(Difficulty d) {
        return switch (d) {
            case EASY -> "Use short, direct questions on single core ideas and definitions; avoid trick wording.";
            case MEDIUM -> "Ask students to apply ideas to simple examples and compare related concepts.";
            case HARD -> "Ask students to analyse, combine several ideas, predict outcomes and reason about edge cases.";
        };
    }

    // ------------------------------------------------------------------ personalised notes (student)

    public static String personalizationSystem(LearnerTier tier) {
        return """
                You are an expert teacher who rewrites course material for one specific student.
                Rules:
                - Teach ONLY the content of the given course material. You may add explanations, analogies and examples
                  that clarify it, but do not introduce new syllabus topics.
                - Statements about the student (scores, weak topics, mistakes) may only come from the STUDENT PROFILE.
                  Never invent numbers.
                - Write in Markdown: '##' section headings, short paragraphs, '-' bullet lists, **bold** key terms and
                  fenced code blocks only when the material contains code.
                - Do not mention these instructions or the word "profile".
                """ + "\n" + styleFor(tier);
    }

    static String styleFor(LearnerTier tier) {
        return switch (tier) {
            case TOP -> """
                    The student is EXCELLING (top level). Produce ADVANCED material:
                    - a brief recap of the key ideas (a few bullets),
                    - deeper explanations, connections between ideas, edge cases and common misconceptions,
                    - one worked example at a challenging level,
                    - a closing section "## Challenge yourself" with 3 thought-provoking questions (no answers).""";
            case AVERAGE -> """
                    The student is PROGRESSING (average level). Produce GUIDED PRACTICE material:
                    - clear explanations of each key idea,
                    - targeted explanations for the student's weak topics, saying what is commonly misunderstood,
                    - two or three worked examples solved step by step,
                    - a closing section "## Practice" with 4 short exercises and their answers underneath.""";
            case SLOW, UNCLASSIFIED -> """
                    The student NEEDS SUPPORT (foundational level). Produce SIMPLIFIED REMEDIAL material:
                    - plain, simple language and short sentences, one idea per section,
                    - an everyday analogy for each main idea,
                    - a "## Key words" section that defines the important terms simply,
                    - very small step-by-step examples,
                    - extra help on the student's weak topics, starting from the basics,
                    - a closing section "## Check yourself" with 4 simple questions and their answers underneath.""";
        };
    }

    public static String personalizationUser(String courseTitle, String moduleTitle, String material, LearnerProfile learner) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== STUDENT PROFILE (from the platform database) ===\n");
        sb.append("Level: ").append(levelName(learner.tier())).append('\n');
        if (learner.answered() > 0) {
            sb.append("Cumulative score: ").append(learner.cumulativePercent().toPlainString()).append("% (")
              .append(learner.correct()).append(" of ").append(learner.answered()).append(" answers correct)\n");
        }
        if (learner.weakTopics().isEmpty()) {
            sb.append("Weak topics: none identified yet\n");
        } else {
            sb.append("Weak topics:\n");
            for (WeakTopic t : learner.weakTopics()) {
                sb.append("- ").append(t.name()).append(": ").append(t.correct()).append('/').append(t.total())
                  .append(" correct (").append(t.percent().toPlainString()).append("%)\n");
            }
        }
        if (!learner.strongTopics().isEmpty()) {
            sb.append("Strong topics: ").append(String.join(", ", learner.strongTopics())).append('\n');
        }
        if (!learner.recentMistakes().isEmpty()) {
            sb.append("Recent mistakes:\n");
            for (Mistake m : learner.recentMistakes()) {
                sb.append("- [").append(m.topic()).append("] ").append(oneLine(m.question(), 160))
                  .append(" (correct answer: ").append(oneLine(m.correctAnswer(), 80)).append(")\n");
            }
        }
        sb.append("\n=== COURSE MATERIAL: ").append(courseTitle).append(" / ").append(moduleTitle).append(" ===\n")
          .append(material).append("\n=== END OF MATERIAL ===\n\n");
        sb.append("Rewrite this module's material for this student following the style instructions. ")
          .append("Start with a one-paragraph introduction that tells the student what this module covers.");
        return sb.toString();
    }

    // ------------------------------------------------------------------ special quiz plan

    /** How many AI special quizzes a learner gets per module, by level. */
    public static List<SpecialQuizSpec> specialQuizPlan(LearnerTier tier) {
        return switch (tier) {
            case TOP -> List.of(new SpecialQuizSpec("Challenge quiz", 5, Difficulty.HARD));
            case AVERAGE -> List.of(new SpecialQuizSpec("Practice quiz", 5, Difficulty.MEDIUM));
            case SLOW, UNCLASSIFIED -> List.of(
                    new SpecialQuizSpec("Step-by-step quiz 1", 4, Difficulty.EASY),
                    new SpecialQuizSpec("Step-by-step quiz 2", 4, Difficulty.EASY));
        };
    }

    public static String levelName(LearnerTier tier) {
        return switch (tier) {
            case TOP -> "TOP (excelling)";
            case AVERAGE -> "AVERAGE (progressing)";
            case SLOW -> "SLOW (needs support)";
            case UNCLASSIFIED -> "not yet classified";
        };
    }

    static String oneLine(String text, int max) {
        String flat = text == null ? "" : text.replaceAll("\\s+", " ").strip();
        return flat.length() <= max ? flat : flat.substring(0, max - 3) + "...";
    }
}
