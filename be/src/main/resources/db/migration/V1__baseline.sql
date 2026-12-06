-- CapiLearnAI baseline schema (MySQL 8+), managed by Flyway.
-- This is the full schema as of CapiLearnAI schema version 4. Databases created before Flyway was
-- introduced are upgraded to version 4 by LegacySchemaUpgrader and then baselined at this migration,
-- so it is never run on them. Later changes go in new files: V2__short_description.sql, V3__..., and
-- an applied migration file must never be edited. Hibernate runs with ddl-auto=none.

-- role: STUDENT or TEACHER. Teachers get a unique, shareable teacher_code.
CREATE TABLE IF NOT EXISTS users (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    full_name     VARCHAR(120) NOT NULL,
    username      VARCHAR(30)  NOT NULL,
    email         VARCHAR(190) NULL,
    password_hash VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    teacher_code  VARCHAR(12)  NULL,
    created_at    DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_users_username UNIQUE (username),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT uk_users_teacher_code UNIQUE (teacher_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- A course belongs to one teacher. subject_code is unique per teacher; students join
-- with (teacher_code, subject_code).
CREATE TABLE IF NOT EXISTS courses (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    teacher_id   BIGINT       NOT NULL,
    subject_code VARCHAR(20)  NOT NULL,
    title        VARCHAR(160) NOT NULL,
    description  TEXT         NOT NULL,
    published    BOOLEAN      NOT NULL,
    created_at   DATETIME(6)  NOT NULL,
    updated_at   DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_course_subject UNIQUE (teacher_id, subject_code),
    CONSTRAINT fk_course_teacher FOREIGN KEY (teacher_id) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- Every course has exactly five modules (created with the course).
CREATE TABLE IF NOT EXISTS course_modules (
    id        BIGINT       NOT NULL AUTO_INCREMENT,
    course_id BIGINT       NOT NULL,
    position  INT          NOT NULL,
    title     VARCHAR(160) NOT NULL,
    summary   TEXT         NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_module_position UNIQUE (course_id, position),
    CONSTRAINT fk_module_course FOREIGN KEY (course_id) REFERENCES courses (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- Teacher base material. kind NOTE: typed text in content. kind FILE: uploaded file, with
-- the extracted text in content (empty when the file has no readable text, e.g. scans).
CREATE TABLE IF NOT EXISTS module_materials (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    module_id    BIGINT       NOT NULL,
    kind         VARCHAR(10)  NOT NULL,
    title        VARCHAR(200) NOT NULL,
    content      MEDIUMTEXT   NOT NULL,
    file_name    VARCHAR(255) NULL,
    content_type VARCHAR(120) NULL,
    file_size    BIGINT       NULL,
    position     INT          NOT NULL,
    created_at   DATETIME(6)  NOT NULL,
    updated_at   DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    KEY idx_material_module (module_id),
    CONSTRAINT fk_material_module FOREIGN KEY (module_id) REFERENCES course_modules (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- File bytes live apart from material rows so listings never load them.
CREATE TABLE IF NOT EXISTS material_files (
    material_id BIGINT   NOT NULL,
    data        LONGBLOB NOT NULL,
    PRIMARY KEY (material_id),
    CONSTRAINT fk_file_material FOREIGN KEY (material_id) REFERENCES module_materials (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS topics (
    id        BIGINT       NOT NULL AUTO_INCREMENT,
    module_id BIGINT       NOT NULL,
    name      VARCHAR(120) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_topic_name UNIQUE (module_id, name),
    CONSTRAINT fk_topic_module FOREIGN KEY (module_id) REFERENCES course_modules (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS enrollments (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    student_id    BIGINT      NOT NULL,
    course_id     BIGINT      NOT NULL,
    tier          VARCHAR(20) NOT NULL,
    enrolled_at   DATETIME(6) NOT NULL,
    classified_at DATETIME(6) NULL,
    updated_at    DATETIME(6) NOT NULL,
    version       BIGINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT uk_enrollment UNIQUE (student_id, course_id),
    CONSTRAINT fk_enrollment_student FOREIGN KEY (student_id) REFERENCES users (id),
    CONSTRAINT fk_enrollment_course FOREIGN KEY (course_id) REFERENCES courses (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- kind BASELINE (module 1, teacher) / CHECKPOINT (modules 2-5, teacher) / SPECIAL (one student, AI).
-- status DRAFT or PUBLISHED. generation: NONE, GENERATING, FAILED (AI drafting state).
CREATE TABLE IF NOT EXISTS quizzes (
    id                BIGINT       NOT NULL AUTO_INCREMENT,
    module_id         BIGINT       NOT NULL,
    enrollment_id     BIGINT       NULL,
    title             VARCHAR(160) NOT NULL,
    kind              VARCHAR(20)  NOT NULL,
    status            VARCHAR(20)  NOT NULL,
    origin            VARCHAR(20)  NOT NULL,
    generation        VARCHAR(20)  NOT NULL,
    generation_error  VARCHAR(500) NULL,
    position          INT          NOT NULL,
    created_at        DATETIME(6)  NOT NULL,
    published_at      DATETIME(6)  NULL,
    PRIMARY KEY (id),
    KEY idx_quiz_module (module_id),
    KEY idx_quiz_enrollment (enrollment_id),
    CONSTRAINT fk_quiz_module FOREIGN KEY (module_id) REFERENCES course_modules (id) ON DELETE CASCADE,
    CONSTRAINT fk_quiz_enrollment FOREIGN KEY (enrollment_id) REFERENCES enrollments (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS questions (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    quiz_id     BIGINT      NOT NULL,
    topic_id    BIGINT      NOT NULL,
    prompt      TEXT        NOT NULL,
    explanation TEXT        NOT NULL,
    difficulty  VARCHAR(10) NOT NULL,
    position    INT         NOT NULL,
    PRIMARY KEY (id),
    KEY idx_question_quiz (quiz_id),
    CONSTRAINT fk_question_quiz FOREIGN KEY (quiz_id) REFERENCES quizzes (id) ON DELETE CASCADE,
    CONSTRAINT fk_question_topic FOREIGN KEY (topic_id) REFERENCES topics (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS answer_options (
    id          BIGINT  NOT NULL AUTO_INCREMENT,
    question_id BIGINT  NOT NULL,
    label       TEXT    NOT NULL,
    is_correct  BOOLEAN NOT NULL,
    position    INT     NOT NULL,
    PRIMARY KEY (id),
    KEY idx_option_question (question_id),
    CONSTRAINT fk_option_question FOREIGN KEY (question_id) REFERENCES questions (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- One attempt per student per quiz: the unique key is the final duplicate guard.
CREATE TABLE IF NOT EXISTS quiz_attempts (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    enrollment_id BIGINT       NOT NULL,
    student_id    BIGINT       NOT NULL,
    quiz_id       BIGINT       NOT NULL,
    correct_count INT          NOT NULL,
    total_count   INT          NOT NULL,
    score_percent DECIMAL(5,2) NOT NULL,
    submitted_at  DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_attempt_student_quiz UNIQUE (student_id, quiz_id),
    KEY idx_attempt_enrollment (enrollment_id),
    CONSTRAINT fk_attempt_enrollment FOREIGN KEY (enrollment_id) REFERENCES enrollments (id) ON DELETE CASCADE,
    CONSTRAINT fk_attempt_student FOREIGN KEY (student_id) REFERENCES users (id),
    CONSTRAINT fk_attempt_quiz FOREIGN KEY (quiz_id) REFERENCES quizzes (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS attempt_answers (
    id                 BIGINT  NOT NULL AUTO_INCREMENT,
    attempt_id         BIGINT  NOT NULL,
    question_id        BIGINT  NOT NULL,
    selected_option_id BIGINT  NOT NULL,
    is_correct         BOOLEAN NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_answer_question UNIQUE (attempt_id, question_id),
    CONSTRAINT fk_answer_attempt FOREIGN KEY (attempt_id) REFERENCES quiz_attempts (id) ON DELETE CASCADE,
    CONSTRAINT fk_answer_question FOREIGN KEY (question_id) REFERENCES questions (id) ON DELETE CASCADE,
    CONSTRAINT fk_answer_option FOREIGN KEY (selected_option_id) REFERENCES answer_options (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS tier_history (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    enrollment_id      BIGINT       NOT NULL,
    tier               VARCHAR(20)  NOT NULL,
    cumulative_percent DECIMAL(5,2) NOT NULL,
    attempt_id         BIGINT       NULL,
    created_at         DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    KEY idx_tier_history_enrollment (enrollment_id),
    CONSTRAINT fk_tier_history_enrollment FOREIGN KEY (enrollment_id) REFERENCES enrollments (id) ON DELETE CASCADE,
    CONSTRAINT fk_tier_history_attempt FOREIGN KEY (attempt_id) REFERENCES quiz_attempts (id) ON DELETE SET NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- AI-adapted study notes for one student and one module (modules 2-5).
-- status: PENDING, GENERATING, READY, FAILED. source_hash detects teacher material changes.
CREATE TABLE IF NOT EXISTS personalized_modules (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    enrollment_id BIGINT       NOT NULL,
    module_id     BIGINT       NOT NULL,
    tier          VARCHAR(20)  NOT NULL,
    status        VARCHAR(20)  NOT NULL,
    content       MEDIUMTEXT   NULL,
    error         VARCHAR(500) NULL,
    source_hash   VARCHAR(64)  NOT NULL,
    model         VARCHAR(120) NULL,
    requested_at  DATETIME(6)  NOT NULL,
    generated_at  DATETIME(6)  NULL,
    version       BIGINT       NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT uk_personalized UNIQUE (enrollment_id, module_id),
    CONSTRAINT fk_personalized_enrollment FOREIGN KEY (enrollment_id) REFERENCES enrollments (id) ON DELETE CASCADE,
    CONSTRAINT fk_personalized_module FOREIGN KEY (module_id) REFERENCES course_modules (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS assistant_messages (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    student_id BIGINT      NOT NULL,
    course_id  BIGINT      NULL,
    role       VARCHAR(12) NOT NULL,
    mode       VARCHAR(30) NOT NULL,
    content    TEXT        NOT NULL,
    source     VARCHAR(12) NOT NULL,
    conversation_id VARCHAR(36) NULL,
    kind       VARCHAR(16) NOT NULL DEFAULT 'TEXT',
    payload    TEXT        NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_assistant_student (student_id, created_at),
    KEY idx_assistant_conversation (student_id, conversation_id, id),
    CONSTRAINT fk_assistant_student FOREIGN KEY (student_id) REFERENCES users (id),
    CONSTRAINT fk_assistant_course FOREIGN KEY (course_id) REFERENCES courses (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
