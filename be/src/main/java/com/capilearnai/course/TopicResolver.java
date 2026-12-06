package com.capilearnai.course;

import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Finds or creates topics by name within a module (case-insensitive), so "Loops" and "loops"
 * written by the teacher or the AI map to the same topic for analytics.
 * Use one {@link Session} per transaction.
 */
@Component
public class TopicResolver {

    public static final int MAX_NAME = 120;

    private final TopicRepository topics;
    private final CourseModuleRepository modules;

    public TopicResolver(TopicRepository topics, CourseModuleRepository modules) {
        this.topics = topics;
        this.modules = modules;
    }

    /**
     * Starts resolving topics for a module. Must be called inside a read-write transaction: the module row is locked
     * until it commits, so two jobs (e.g. two students' AI quizzes, or a teacher saving at the same time) can't both
     * create the same new topic and break the unique name rule.
     */
    public Session session(CourseModule module) {
        modules.lockById(module.getId());
        return new Session(module);
    }

    public final class Session {
        private final CourseModule module;
        private final Map<String, Topic> byKey = new HashMap<>();

        private Session(CourseModule module) {
            this.module = module;
            List<Topic> existing = topics.findByModuleCurrent(module.getId());
            for (Topic t : existing) {
                byKey.put(key(t.getName()), t);
            }
        }

        public Topic resolve(String rawName) {
            String name = normalise(rawName);
            return byKey.computeIfAbsent(key(name), k -> topics.save(new Topic(module, name)));
        }
    }

    static String normalise(String raw) {
        String name = raw == null ? "" : raw.replaceAll("\\s+", " ").strip();
        if (name.isEmpty()) {
            name = "General";
        }
        if (name.length() > MAX_NAME) {
            name = name.substring(0, MAX_NAME).strip();
        }
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }
}
