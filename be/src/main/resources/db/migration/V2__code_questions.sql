-- Python coding exercises: a question can be multiple choice (CHOICE) or code (CODE).
-- A CODE question has starter code and test cases; students' code runs in their own browser and the
-- answer records the code and how many tests passed.

ALTER TABLE questions
    ADD COLUMN kind         VARCHAR(10) NOT NULL DEFAULT 'CHOICE' AFTER position,
    ADD COLUMN starter_code TEXT        NULL AFTER kind;

CREATE TABLE IF NOT EXISTS question_tests (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    question_id BIGINT       NOT NULL,
    position    INT          NOT NULL,
    label       VARCHAR(200) NOT NULL,
    code        TEXT         NOT NULL,
    PRIMARY KEY (id),
    KEY idx_question_test (question_id, position),
    CONSTRAINT fk_question_test FOREIGN KEY (question_id) REFERENCES questions (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

ALTER TABLE attempt_answers
    MODIFY selected_option_id BIGINT NULL,
    ADD COLUMN code         TEXT NULL,
    ADD COLUMN tests_passed INT  NULL,
    ADD COLUMN tests_total  INT  NULL;
