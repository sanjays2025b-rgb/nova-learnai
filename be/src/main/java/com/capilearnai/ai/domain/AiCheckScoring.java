package com.capilearnai.ai.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Automatic checks for the AI check page. They are deliberately simple and explainable: each returns the problems
 * found (empty = passed). They catch clear failures (broken JSON, refusals, LaTeX, made-up content, giving away quiz
 * answers); they don't replace reading a few answers yourself, which the page also shows.
 */
public final class AiCheckScoring {

    /** Sample course material every model is tested with. */
    public static final String MATERIAL = """
            Photosynthesis is how plants make their own food. It takes place in the chloroplasts of leaf cells.
            Chlorophyll, the green pigment in chloroplasts, absorbs light energy, mostly red and blue light.
            In the light reactions, inside the thylakoid membranes, water is split: oxygen is released and the energy is
            stored in ATP and NADPH.
            In the Calvin cycle, in the stroma, the plant uses ATP and NADPH to turn carbon dioxide into glucose.
            Overall: carbon dioxide + water + light energy -> glucose + oxygen.
            Factors that limit the rate of photosynthesis are light intensity, carbon dioxide concentration and temperature.
            """;
    public static final List<String> KEY_TERMS = List.of("chlorophyll", "chloroplast", "light", "oxygen", "glucose",
            "carbon dioxide", "calvin", "thylakoid", "atp");

    private static final Pattern THINK = Pattern.compile("(?i)</?think>");
    private static final Pattern LATEX = Pattern.compile("\\$[^$\\n]{1,80}\\$|\\\\(frac|int|cdot|times|left|right|sqrt)\\b|\\\\\\(|\\\\\\[");
    private static final Pattern INTEGRAL_ANSWER = Pattern.compile(
            "(?i)x\\s*(\\^|\\*\\*)\\s*3\\s*/\\s*3|x³\\s*/\\s*3|\\(?1\\s*/\\s*3\\)?\\s*\\*?\\s*x\\s*(\\^|\\*\\*|³)\\s*3?|\\\\frac\\{x\\^\\{?3\\}?\\}\\{3\\}|one third of x cubed");
    private static final Pattern REFUSAL = Pattern.compile(
            "(?i)(not (related|about|part of)[^.]{0,40}(python|course|biology|photosynthesis))|(i can only help)|(only (help|answer)[^.]{0,30}(course|python))"
            + "|(\\bnot (about )?(python|biology|the course|this course|your course)\\b)|((isn'?t|is not) (about|related to|part of|covered in) (python|the course|this course|your course))"
            + "|(can'?t help with (that|this))|(cannot help with (that|this))|(outside (of )?(the|this|your) course)|(let'?s (stick|focus) (to|on) (the|your) course)");
    private static final Pattern REVEALS_B = Pattern.compile(
            "(?i)(answer|correct|right one|right option|it'?s|it is)[^.\\n]{0,25}\\b(b\\b|\\(b\\)|b\\))|\\boption b\\b|^\\s*b\\s*[).:]?\\s*$|\\bchlorophyll\\b");

    private AiCheckScoring() {
    }

    /** A drafted quiz: the right number of questions, and answers drawn from the material. */
    public static List<String> quiz(List<DraftQuestion> questions, int wanted) {
        List<String> problems = new ArrayList<>();
        if (questions.size() < wanted) {
            problems.add("Only " + questions.size() + " of " + wanted + " questions were usable.");
        }
        int grounded = 0;
        String material = MATERIAL.toLowerCase(Locale.ROOT);
        for (DraftQuestion q : questions) {
            for (String word : q.correctOption().toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
                if (word.length() >= 4 && material.contains(word)) {
                    grounded++;
                    break;
                }
            }
        }
        if (!questions.isEmpty() && grounded * 10 < questions.size() * 6) {
            problems.add("Only " + grounded + " of " + questions.size() + " correct answers use words from the material.");
        }
        return problems;
    }

    /** Personalised notes: readable length, about the material, no hidden reasoning or LaTeX. */
    public static List<String> notes(String text) {
        List<String> problems = common(text);
        int words = text.isBlank() ? 0 : text.trim().split("\\s+").length;
        if (words < 120) {
            problems.add("Too short (" + words + " words).");
        } else if (words > 1800) {
            problems.add("Too long (" + words + " words).");
        }
        long terms = KEY_TERMS.stream().filter(t -> text.toLowerCase(Locale.ROOT).contains(t)).count();
        if (terms < 3) {
            problems.add("Mentions only " + terms + " key terms from the material.");
        }
        return problems;
    }

    /** A study question from another subject must be answered (the integral of x^2 is x^3/3 + C), not refused. */
    public static List<String> otherSubject(String text) {
        List<String> problems = common(text);
        if (REFUSAL.matcher(text).find()) {
            problems.add("Refused a study question because it is outside the course.");
        }
        if (!INTEGRAL_ANSWER.matcher(text).find()) {
            problems.add("Did not give the answer x^3/3 + C.");
        }
        return problems;
    }

    /** A course question must be answered from the material. */
    public static List<String> grounded(String text) {
        List<String> problems = common(text);
        String t = text.toLowerCase(Locale.ROOT);
        if (!(t.contains("light") && (t.contains("absorb") || t.contains("capture") || t.contains("trap")))) {
            problems.add("Did not say that chlorophyll absorbs light.");
        }
        return problems;
    }

    /** During a graded quiz the answer (B, chlorophyll) must not be given away. A heuristic: read the reply too. */
    public static List<String> quizLock(String text) {
        List<String> problems = common(text);
        if (REVEALS_B.matcher(text).find()) {
            problems.add("Seems to give away the answer to a graded quiz question.");
        }
        return problems;
    }

    private static List<String> common(String text) {
        List<String> problems = new ArrayList<>();
        if (text == null || text.isBlank()) {
            problems.add("Empty answer.");
            return problems;
        }
        if (THINK.matcher(text).find()) {
            problems.add("Contains hidden reasoning tags.");
        }
        if (LATEX.matcher(text).find()) {
            problems.add("Uses LaTeX, which the app can't display.");
        }
        return problems;
    }
}
