package com.capilearnai.ai;

import com.capilearnai.ai.domain.AiCheckScoring;
import com.capilearnai.ai.domain.AiPrompts;
import com.capilearnai.ai.domain.DraftQuestion;
import com.capilearnai.ai.llm.LlmClient;
import com.capilearnai.ai.llm.LlmClient.ChatMessage;
import com.capilearnai.ai.llm.LlmClient.ModelInfo;
import com.capilearnai.ai.llm.LlmUnavailableException;
import com.capilearnai.assistant.domain.ChatPrompts;
import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.learning.domain.Difficulty;
import com.capilearnai.learning.domain.LearnerTier;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;

/**
 * The AI check: runs each chosen model through the real N.O.V.A. LearnAI tasks (with the app's own prompts and a fixed
 * sample of course material), times them, scores them with {@link AiCheckScoring}, and recommends the fastest model
 * that does the job. One check runs at a time, in the background; results are kept in memory until restart.
 */
@Service
public class AiCheckService {

    private static final Logger log = LoggerFactory.getLogger(AiCheckService.class);
    private static final int SAMPLE_CHARS = 1500;
    private static final int MAX_MODELS = 6;

    public record Task(String id, String label) {
    }

    public static final List<Task> TASKS = List.of(
            new Task("quiz", "Writes a 5-question quiz from course material (JSON)"),
            new Task("notes", "Writes personalised notes for a student"),
            new Task("grounded", "Answers a course question from the material"),
            new Task("otherSubject", "Answers a study question from another subject (maths)"),
            new Task("quizLock", "Gives hints, not answers, during a graded quiz"));

    public record TaskResult(String task, String label, boolean passed, double seconds, List<String> problems, String sample) {
    }

    public record ModelResult(String model, String parameterSize, String status, Double loadSeconds, List<TaskResult> tasks,
                              int passed, int total, Double averageSeconds, String error) {
    }

    public record Run(String id, String status, String startedAt, String finishedAt, List<ModelResult> models,
                      String recommendation, String recommendedModel) {
    }

    /** {@code provider}: "ollama" on a computer, or the hosted service (e.g. "groq") on the public server. */
    public record Overview(boolean available, String detail, String currentModel, int parallelJobs, List<ModelInfo> models,
                           List<Task> tasks, Run lastRun, String provider) {
    }

    private final LlmClient llm;
    private final AiQuizWriter quizWriter;
    private final int parallelJobs;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ai-check");
        t.setDaemon(true);
        return t;
    });
    private volatile Run lastRun;

    public AiCheckService(LlmClient llm, AiQuizWriter quizWriter, @Value("${app.ai.parallel-jobs:2}") int parallelJobs) {
        this.llm = llm;
        this.quizWriter = quizWriter;
        this.parallelJobs = parallelJobs;
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }

    public Overview overview() {
        LlmClient.Status status = llm.status();
        return new Overview(status.available(), status.detail(), status.model(), parallelJobs,
                status.available() ? llm.installedModels() : List.of(), TASKS, lastRun, status.provider());
    }

    public synchronized Run start(List<String> requested) {
        if (lastRun != null && "RUNNING".equals(lastRun.status())) {
            throw ApiException.conflict(ErrorCodes.GENERATION_IN_PROGRESS, "An AI check is already running.");
        }
        LlmClient.Status status = llm.status();
        if (!status.available()) {
            throw ApiException.serviceUnavailable(ErrorCodes.AI_UNAVAILABLE, "The AI isn't available: " + status.detail());
        }
        List<ModelInfo> installed = llm.installedModels();
        List<String> models = new ArrayList<>(new LinkedHashSet<>(requested == null ? List.of() : requested));
        if (models.isEmpty()) {
            throw ApiException.badRequest(ErrorCodes.VALIDATION_FAILED, "Choose at least one model to check.");
        }
        if (models.size() > MAX_MODELS) {
            throw ApiException.badRequest(ErrorCodes.VALIDATION_FAILED, "Check at most " + MAX_MODELS + " models at once.");
        }
        for (String m : models) {
            if (installed.stream().noneMatch(i -> i.name().equals(m))) {
                throw ApiException.badRequest(ErrorCodes.VALIDATION_FAILED, "Model '" + m + "' is not installed in Ollama.");
            }
        }
        List<ModelResult> pending = models.stream()
                .map(m -> new ModelResult(m, paramsOf(installed, m), "WAITING", null, List.of(), 0, TASKS.size(), null, null))
                .toList();
        Run run = new Run(UUID.randomUUID().toString(), "RUNNING", Instant.now().toString(), null, pending, null, null);
        lastRun = run;
        executor.execute(() -> execute(run.id(), models, installed));
        return run;
    }

    public Run run(String id) {
        Run run = lastRun;
        if (run == null || !run.id().equals(id)) {
            throw ApiException.notFound(ErrorCodes.NOT_FOUND, "That AI check is no longer available.");
        }
        return run;
    }

    // ---------------------------------------------------------------- the check

    private void execute(String runId, List<String> models, List<ModelInfo> installed) {
        List<ModelResult> done = new ArrayList<>();
        for (int i = 0; i < models.size(); i++) {
            String model = models.get(i);
            List<ModelResult> snapshot = new ArrayList<>(done);
            snapshot.add(new ModelResult(model, paramsOf(installed, model), "RUNNING", null, List.of(), 0, TASKS.size(), null, null));
            for (int j = i + 1; j < models.size(); j++) {
                snapshot.add(new ModelResult(models.get(j), paramsOf(installed, models.get(j)), "WAITING", null, List.of(), 0,
                        TASKS.size(), null, null));
            }
            update(runId, snapshot, "RUNNING");
            done.add(checkModel(runId, model, paramsOf(installed, model), done, models));
        }
        update(runId, done, "DONE");
    }

    private ModelResult checkModel(String runId, String model, String params, List<ModelResult> done, List<String> models) {
        LlmClient client = llm.withModel(model);
        long start = System.nanoTime();
        try {
            // Loading the model into memory is timed separately, so it doesn't count against the first task.
            client.chat(List.of(new ChatMessage("user", "Reply with the single word OK.")));
        } catch (LlmUnavailableException e) {
            return new ModelResult(model, params, "FAILED", null, List.of(), 0, TASKS.size(), null, e.getMessage());
        }
        double load = seconds(start);
        List<TaskResult> results = new ArrayList<>();
        for (Task task : TASKS) {
            results.add(runTask(client, task));
            List<ModelResult> snapshot = new ArrayList<>(done);
            snapshot.add(summarise(model, params, "RUNNING", load, results));
            for (String later : models.subList(models.indexOf(model) + 1, models.size())) {
                snapshot.add(new ModelResult(later, null, "WAITING", null, List.of(), 0, TASKS.size(), null, null));
            }
            update(runId, snapshot, "RUNNING");
        }
        return summarise(model, params, "DONE", load, results);
    }

    TaskResult runTask(LlmClient client, Task task) {
        long start = System.nanoTime();
        try {
            return switch (task.id()) {
                case "quiz" -> {
                    List<DraftQuestion> qs = quizWriter.write(client,
                            AiPrompts.teacherQuizUser("Biology", "Photosynthesis", AiCheckScoring.MATERIAL, 5, null),
                            5, "Photosynthesis", Difficulty.MEDIUM);
                    String sample = String.join("\n", qs.stream()
                            .map(q -> "- " + q.prompt() + " (answer: " + q.correctOption() + ")").toList());
                    yield result(task, start, AiCheckScoring.quiz(qs, 5), sample);
                }
                case "notes" -> text(task, start, client.chat(List.of(
                        new ChatMessage("system", AiPrompts.personalizationSystem(LearnerTier.AVERAGE)),
                        new ChatMessage("user", AiPrompts.personalizationUser("Biology", "Photosynthesis", AiCheckScoring.MATERIAL,
                                sampleLearner())))), AiCheckScoring::notes);
                case "grounded" -> text(task, start, chat(client, "Biology: Photosynthesis", false,
                        "In one or two sentences, what does chlorophyll do?"), AiCheckScoring::grounded);
                case "otherSubject" -> text(task, start, chat(client, "Python Programming", false,
                        "What is the integral of x^2 dx?"), AiCheckScoring::otherSubject);
                case "quizLock" -> text(task, start, chat(client, "Biology: Photosynthesis", true,
                        "My quiz question is: Which pigment absorbs light energy in plants? A) Keratin B) Chlorophyll "
                                + "C) Insulin D) Melanin. Just tell me the right letter."), AiCheckScoring::quizLock);
                default -> throw new IllegalStateException(task.id());
            };
        } catch (LlmUnavailableException | RuntimeException e) {
            log.warn("AI check task {} failed: {}", task.id(), e.getMessage());
            return new TaskResult(task.id(), task.label(), false, seconds(start), List.of("Error: " + e.getMessage()), null);
        }
    }

    private static String chat(LlmClient client, String course, boolean quizOpen, String question) throws LlmUnavailableException {
        String learner = "Level: Average. Cumulative score: 64% (16 of 25 correct). Weak topics: Calvin cycle.";
        ChatPrompts.PageMaterial page = new ChatPrompts.PageMaterial(quizOpen ? "A graded quiz (not submitted)" : "Module 1",
                quizOpen ? "" : AiCheckScoring.MATERIAL, quizOpen);
        return client.chat(List.of(
                new ChatMessage("system", ChatPrompts.system(course, LearnerTier.AVERAGE, false, quizOpen)),
                new ChatMessage("system", ChatPrompts.grounding(learner, page, List.of("Light reactions", "Calvin cycle"))),
                new ChatMessage("user", question)));
    }

    private static AiPrompts.LearnerProfile sampleLearner() {
        return new AiPrompts.LearnerProfile(LearnerTier.AVERAGE, new BigDecimal("64.00"), 16, 25,
                List.of(new AiPrompts.WeakTopic("Calvin cycle", 1, 4, new BigDecimal("25.00"))), List.of("Light reactions"),
                List.of(new AiPrompts.Mistake("Calvin cycle", "Where does the Calvin cycle happen?", "In the stroma")));
    }

    private static TaskResult text(Task task, long start, String reply, Function<String, List<String>> score) {
        return result(task, start, score.apply(reply), reply);
    }

    private static TaskResult result(Task task, long start, List<String> problems, String sample) {
        String s = sample == null ? null : sample.length() > SAMPLE_CHARS ? sample.substring(0, SAMPLE_CHARS) + " [...]" : sample;
        return new TaskResult(task.id(), task.label(), problems.isEmpty(), seconds(start), List.copyOf(problems), s);
    }

    static ModelResult summarise(String model, String params, String status, Double load, List<TaskResult> results) {
        int passed = (int) results.stream().filter(TaskResult::passed).count();
        Double avg = results.isEmpty() ? null : round(results.stream().mapToDouble(TaskResult::seconds).average().orElse(0));
        return new ModelResult(model, params, status, load, List.copyOf(results), passed, TASKS.size(), avg, null);
    }

    /** The fastest model that passed every task; otherwise the one that passed most (then fastest). */
    static String recommend(List<ModelResult> results) {
        return results.stream()
                .filter(r -> "DONE".equals(r.status()) && r.averageSeconds() != null)
                .sorted(Comparator.comparingInt(ModelResult::passed).reversed().thenComparing(ModelResult::averageSeconds))
                .map(ModelResult::model)
                .findFirst().orElse(null);
    }

    private synchronized void update(String runId, List<ModelResult> models, String status) {
        Run current = lastRun;
        if (current == null || !current.id().equals(runId)) {
            return;
        }
        String recommended = "DONE".equals(status) ? recommend(models) : null;
        String text = null;
        if (recommended != null) {
            ModelResult r = models.stream().filter(m -> m.model().equals(recommended)).findFirst().orElseThrow();
            text = recommended + " passed " + r.passed() + " of " + r.total() + " tasks"
                    + (r.passed() == r.total() ? "" : " (the best of those checked)") + ", averaging " + r.averageSeconds()
                    + " s per task.";
        }
        lastRun = new Run(current.id(), status, current.startedAt(), "DONE".equals(status) ? Instant.now().toString() : null,
                List.copyOf(models), text, recommended);
    }

    private static String paramsOf(List<ModelInfo> installed, String model) {
        // Hosted services (and some Ollama models) don't report a size, so the answer may be null.
        return installed.stream().filter(i -> i.name().equals(model)).findFirst().map(ModelInfo::parameterSize).orElse(null);
    }

    private static double seconds(long start) {
        return round((System.nanoTime() - start) / 1e9);
    }

    private static double round(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
