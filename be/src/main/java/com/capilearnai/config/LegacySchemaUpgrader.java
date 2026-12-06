package com.capilearnai.config;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Statement;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Brings databases created before Flyway up to schema version 4, so that Flyway can baseline them.
 * Runs once at startup, before Flyway (see {@link FlywayOrderConfig}); it does nothing once Flyway has taken over
 * (a {@code flyway_schema_history} table exists) and nothing on a new, empty database (Flyway creates it).
 *
 * <ul>
 *   <li>Version 1 (single sample course, no {@code schema_version} table): its tables are dropped and Flyway
 *   creates the current schema. The old sample data is not carried over.</li>
 *   <li>Version 2 to 3: sign-in moves from email to username; each account gets a username derived from its
 *   email, and the mapping is logged once.</li>
 *   <li>Version 3 to 4: assistant messages gain conversations and in-chat practice questions.</li>
 * </ul>
 * Version 4 is the Flyway baseline ({@code db/migration/V1__baseline.sql}). All new schema changes are Flyway
 * migrations, never code here.
 */
@Component(LegacySchemaUpgrader.BEAN_NAME)
public class LegacySchemaUpgrader {

    public static final String BEAN_NAME = "legacySchemaUpgrader";

    /** The last version managed by this class; Flyway's V1 baseline equals it. */
    public static final int FINAL_VERSION = 4;

    static final String BASELINE_SCRIPT = "db/migration/V1__baseline.sql";

    private static final Logger log = LoggerFactory.getLogger(LegacySchemaUpgrader.class);

    /** Tables of the version 1 schema, dropped children first. */
    static final List<String> V1_TABLES = List.of(
            "assistant_messages", "content_completions", "tier_history", "attempt_answers", "quiz_attempts",
            "enrollments", "answer_options", "questions", "quizzes", "learning_contents", "topics",
            "course_modules", "courses", "users");

    private final DataSource dataSource;
    private final JdbcTemplate jdbc;

    public LegacySchemaUpgrader(DataSource dataSource) {
        this.dataSource = dataSource;
        this.jdbc = new JdbcTemplate(dataSource);
    }

    @PostConstruct
    public void upgrade() {
        if (tableExists("flyway_schema_history")) {
            return;
        }
        int version = currentVersion();
        if (version == 0) {
            if (tableExists("learning_contents")) {
                log.warn("Version 1 CapiLearnAI schema detected. Its tables (the old sample course, accounts and attempts) "
                        + "are removed and the current schema is created.");
                dropTables(V1_TABLES);
            }
            return;
        }
        if (version > FINAL_VERSION) {
            throw new IllegalStateException("Database schema version " + version
                    + " is newer than this application supports (" + FINAL_VERSION + ").");
        }
        if (version == FINAL_VERSION) {
            return;
        }

        log.info("Upgrading the N.O.V.A. LearnAI database from schema version {} to {} before Flyway takes over.", version, FINAL_VERSION);
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator(new ClassPathResource(BASELINE_SCRIPT));
        populator.setContinueOnError(false);
        populator.execute(dataSource);
        if (version == 2) {
            migrateToUsernames();
        }
        migrateAssistantConversations();
        jdbc.update("UPDATE schema_version SET version = ?, applied_at = ? WHERE id = 1", FINAL_VERSION,
                java.sql.Timestamp.from(Instant.now()));
        log.info("Database schema is at version {}; Flyway will record it as its baseline.", FINAL_VERSION);
    }

    /** v2 -> v3: adds users.username, fills it from each email's local part, and makes email optional. */
    private void migrateToUsernames() {
        if (!columnExists("users", "username")) {
            jdbc.execute("ALTER TABLE users ADD COLUMN username VARCHAR(30) NULL AFTER full_name");
        }
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, email, username FROM users ORDER BY id");
        Set<String> taken = new HashSet<>();
        for (Map<String, Object> row : rows) {
            Object existing = row.get("username");
            if (existing != null) {
                taken.add(existing.toString());
            }
        }
        StringBuilder mapping = new StringBuilder();
        for (Map<String, Object> row : rows) {
            if (row.get("username") != null) {
                continue;
            }
            String email = String.valueOf(row.get("email"));
            String username = uniqueUsername(usernameFromEmail(email), taken);
            jdbc.update("UPDATE users SET username = ? WHERE id = ?", username, row.get("id"));
            mapping.append("\n    ").append(email).append("  ->  ").append(username);
        }
        jdbc.execute("ALTER TABLE users MODIFY username VARCHAR(30) NOT NULL, MODIFY email VARCHAR(190) NULL");
        if (!indexExists("users", "uk_users_username")) {
            jdbc.execute("ALTER TABLE users ADD CONSTRAINT uk_users_username UNIQUE (username)");
        }
        if (!mapping.isEmpty()) {
            log.warn("Sign-in now uses usernames. Existing accounts keep their passwords and sign in with:{}", mapping);
        }
    }

    /** v3 -> v4: assistant messages belong to conversations and can carry a practice question. */
    private void migrateAssistantConversations() {
        if (!columnExists("assistant_messages", "conversation_id")) {
            jdbc.execute("ALTER TABLE assistant_messages ADD COLUMN conversation_id VARCHAR(36) NULL AFTER source");
        }
        if (!columnExists("assistant_messages", "kind")) {
            jdbc.execute("ALTER TABLE assistant_messages ADD COLUMN kind VARCHAR(16) NOT NULL DEFAULT 'TEXT' AFTER conversation_id");
        }
        if (!columnExists("assistant_messages", "payload")) {
            jdbc.execute("ALTER TABLE assistant_messages ADD COLUMN payload TEXT NULL AFTER kind");
        }
        if (!indexExists("assistant_messages", "idx_assistant_conversation")) {
            jdbc.execute("ALTER TABLE assistant_messages ADD KEY idx_assistant_conversation (student_id, conversation_id, id)");
        }
    }

    /** The part of an email before @, reduced to the characters a username allows. */
    static String usernameFromEmail(String email) {
        String local = email == null ? "" : email.split("@", 2)[0].toLowerCase(Locale.ROOT);
        String cleaned = local.replaceAll("[^a-z0-9._-]", "").replaceAll("^[._-]+", "");
        if (cleaned.length() > 26) {
            cleaned = cleaned.substring(0, 26);
        }
        return cleaned.length() < 3 ? "user" + cleaned : cleaned;
    }

    static String uniqueUsername(String base, Set<String> taken) {
        String candidate = base;
        for (int n = 2; taken.contains(candidate); n++) {
            candidate = base + n;
        }
        taken.add(candidate);
        return candidate;
    }

    private boolean columnExists(String table, String column) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns "
                + "WHERE table_schema = DATABASE() AND table_name = ? AND column_name = ?", Integer.class, table, column);
        return count != null && count > 0;
    }

    private boolean indexExists(String table, String index) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.statistics "
                + "WHERE table_schema = DATABASE() AND table_name = ? AND index_name = ?", Integer.class, table, index);
        return count != null && count > 0;
    }

    int currentVersion() {
        if (!tableExists("schema_version")) {
            return 0;
        }
        List<Integer> rows = jdbc.queryForList("SELECT version FROM schema_version WHERE id = 1", Integer.class);
        return rows.isEmpty() ? 0 : rows.get(0);
    }

    boolean tableExists(String table) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = ?",
                Integer.class, table);
        return count != null && count > 0;
    }

    private void dropTables(List<String> tables) {
        // FOREIGN_KEY_CHECKS is per connection, so run everything on one connection.
        jdbc.execute((Statement statement) -> {
            statement.execute("SET FOREIGN_KEY_CHECKS = 0");
            try {
                for (String table : tables) {
                    statement.execute("DROP TABLE IF EXISTS `" + table + "`");
                }
            } finally {
                statement.execute("SET FOREIGN_KEY_CHECKS = 1");
            }
            return null;
        });
    }
}
