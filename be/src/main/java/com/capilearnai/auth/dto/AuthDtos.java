package com.capilearnai.auth.dto;

import com.capilearnai.user.Role;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class AuthDtos {

    /** 3-30 characters: letters, digits, dot, underscore or hyphen, starting with a letter or digit. */
    public static final String USERNAME_PATTERN = "^[A-Za-z0-9][A-Za-z0-9._-]{2,29}$";
    public static final String USERNAME_RULE =
            "Username must be 3 to 30 characters: letters, numbers, dots, underscores or hyphens, starting with a letter or number";

    private AuthDtos() {
    }

    /** @param role the portal the account is created in: STUDENT or TEACHER */
    public record RegisterRequest(
            @NotBlank(message = "Full name is required")
            @Size(min = 2, max = 120, message = "Full name must be 2 to 120 characters")
            String fullName,

            @NotBlank(message = "Username is required")
            @Pattern(regexp = USERNAME_PATTERN, message = USERNAME_RULE)
            String username,

            @NotBlank(message = "Password is required")
            @Size(min = 8, max = 72, message = "Password must be 8 to 72 characters")
            @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).+$", message = "Password must contain at least one letter and one number")
            String password,

            @NotNull(message = "Choose the student or teacher portal")
            Role role,

            /** Needed for teacher accounts when the server sets TEACHER_SIGNUP_CODE; ignored for students. */
            @Size(max = 64, message = "The teacher sign-up code is too long")
            String teacherSignupCode) {

        public RegisterRequest(String fullName, String username, String password, Role role) {
            this(fullName, username, password, role, null);
        }
    }

    /** Public sign-up settings the forms need before an account exists. */
    public record AuthOptions(boolean teacherSignupCodeRequired) {
    }

    /** @param role the portal being signed into; must match the account's role */
    public record LoginRequest(
            @NotBlank(message = "Username is required") @Size(max = 30, message = "Username is too long") String username,
            @NotBlank(message = "Password is required") String password,
            @NotNull(message = "Choose the student or teacher portal") Role role) {
    }

    public record UserProfile(Long id, String fullName, String username, Role role, String teacherCode) {
    }

    public record AuthResponse(String token, String expiresAt, UserProfile user) {
    }
}
