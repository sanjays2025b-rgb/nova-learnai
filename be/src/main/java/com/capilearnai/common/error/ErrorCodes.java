package com.capilearnai.common.error;

/** Stable error codes returned in API error bodies. The frontend relies on these values. */
public final class ErrorCodes {
    public static final String VALIDATION_FAILED = "VALIDATION_FAILED";
    public static final String MALFORMED_REQUEST = "MALFORMED_REQUEST";
    public static final String INVALID_CREDENTIALS = "INVALID_CREDENTIALS";
    public static final String UNAUTHORIZED = "UNAUTHORIZED";
    public static final String FORBIDDEN = "FORBIDDEN";
    public static final String NOT_FOUND = "NOT_FOUND";
    public static final String NOT_ENROLLED = "NOT_ENROLLED";
    public static final String MODULE_LOCKED = "MODULE_LOCKED";
    public static final String QUIZ_NOT_AVAILABLE = "QUIZ_NOT_AVAILABLE";
    public static final String QUIZ_ALREADY_SUBMITTED = "QUIZ_ALREADY_SUBMITTED";
    public static final String INVALID_SUBMISSION = "INVALID_SUBMISSION";
    public static final String CONCURRENT_UPDATE = "CONCURRENT_UPDATE";
    public static final String AI_UNAVAILABLE = "AI_UNAVAILABLE";
    public static final String WRONG_PORTAL = "WRONG_PORTAL";
    public static final String SUBJECT_CODE_TAKEN = "SUBJECT_CODE_TAKEN";
    public static final String COURSE_NOT_FOUND = "COURSE_NOT_FOUND";
    public static final String ALREADY_ENROLLED = "ALREADY_ENROLLED";
    public static final String PRACTICE_ANSWERED = "PRACTICE_ANSWERED";
    public static final String USERNAME_TAKEN = "USERNAME_TAKEN";
    public static final String TEACHER_NOT_FOUND = "TEACHER_NOT_FOUND";
    public static final String COURSE_IN_USE = "COURSE_IN_USE";
    public static final String COURSE_NOT_READY = "COURSE_NOT_READY";
    public static final String QUIZ_LOCKED = "QUIZ_LOCKED";
    public static final String QUIZ_INVALID = "QUIZ_INVALID";
    public static final String NO_MATERIAL = "NO_MATERIAL";
    public static final String UNSUPPORTED_FILE = "UNSUPPORTED_FILE";
    public static final String UNREADABLE_FILE = "UNREADABLE_FILE";
    public static final String FILE_TOO_LARGE = "FILE_TOO_LARGE";
    public static final String GENERATION_IN_PROGRESS = "GENERATION_IN_PROGRESS";
    public static final String TOO_MANY_ATTEMPTS = "TOO_MANY_ATTEMPTS";
    public static final String TEACHER_SIGNUP_CODE = "TEACHER_SIGNUP_CODE";
    public static final String INTERNAL_ERROR = "INTERNAL_ERROR";

    private ErrorCodes() {
    }
}
