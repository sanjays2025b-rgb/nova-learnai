package com.capilearnai.auth;

import com.capilearnai.auth.dto.AuthDtos.AuthOptions;
import com.capilearnai.auth.dto.AuthDtos.AuthResponse;
import com.capilearnai.auth.dto.AuthDtos.LoginRequest;
import com.capilearnai.auth.dto.AuthDtos.RegisterRequest;
import com.capilearnai.auth.dto.AuthDtos.UserProfile;
import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.security.JwtService;
import com.capilearnai.security.JwtService.IssuedToken;
import com.capilearnai.user.Role;
import com.capilearnai.user.User;
import com.capilearnai.user.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * Registration and sign-in for both portals. One account per username (case-insensitive): a username used for a
 * student account cannot also register as a teacher, and each portal only accepts its own accounts.
 */
@Service
public class AuthService {

    static final int TEACHER_CODE_ATTEMPTS = 20;

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TeacherCodeGenerator codes;
    /** Compared against when the username is unknown, so response time doesn't reveal which usernames exist. */
    private final String dummyHash;

    /** Blank means anyone may create a teacher account (fine while the site is only on this computer). */
    private final String teacherSignupCode;

    AuthService(UserRepository users, PasswordEncoder passwordEncoder, JwtService jwtService, TeacherCodeGenerator codes) {
        this(users, passwordEncoder, jwtService, codes, "");
    }

    @Autowired
    public AuthService(UserRepository users, PasswordEncoder passwordEncoder, JwtService jwtService, TeacherCodeGenerator codes,
                       @Value("${app.signup.teacher-code:}") String teacherSignupCode) {
        this.teacherSignupCode = teacherSignupCode == null ? "" : teacherSignupCode.trim();
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.codes = codes;
        this.dummyHash = passwordEncoder.encode("timing-equaliser-" + System.nanoTime());
    }

    public AuthOptions options() {
        return new AuthOptions(!teacherSignupCode.isEmpty());
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (request.role() == Role.TEACHER && !teacherSignupCode.isEmpty() && !codeMatches(request.teacherSignupCode())) {
            throw ApiException.forbidden(ErrorCodes.TEACHER_SIGNUP_CODE, request.teacherSignupCode() == null
                    || request.teacherSignupCode().isBlank()
                    ? "Enter the teacher sign-up code. It is shown in the N.O.V.A. LearnAI window on the computer running the site."
                    : "That teacher sign-up code is not right. Check it in the N.O.V.A. LearnAI window on the computer running the site.");
        }
        String username = normalise(request.username());
        if (users.existsByUsername(username)) {
            throw ApiException.conflict(ErrorCodes.USERNAME_TAKEN,
                    "The username " + username + " is already taken. Choose another one.");
        }
        String name = request.fullName().trim();
        String hash = passwordEncoder.encode(request.password());
        User user = request.role() == Role.TEACHER
                ? User.teacher(name, username, hash, uniqueTeacherCode())
                : new User(name, username, hash, Role.STUDENT);
        return respond(users.saveAndFlush(user));
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        User user = users.findByUsername(normalise(request.username())).orElse(null);
        if (user == null) {
            passwordEncoder.matches(request.password(), dummyHash);
            throw invalidCredentials();
        }
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw invalidCredentials();
        }
        if (user.getRole() != request.role()) {
            String portal = user.getRole() == Role.TEACHER ? "teacher" : "student";
            throw ApiException.unauthorized(ErrorCodes.WRONG_PORTAL,
                    "This is a " + portal + " account. Please sign in through the " + portal + " portal.");
        }
        return respond(user);
    }

    @Transactional(readOnly = true)
    public UserProfile profile(Long userId) {
        User user = users.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized(ErrorCodes.UNAUTHORIZED, "Your account no longer exists."));
        return toProfile(user);
    }

    /** Constant-time, case-insensitive comparison so the code can't be found by timing. */
    private boolean codeMatches(String given) {
        if (given == null) {
            return false;
        }
        byte[] a = given.trim().toUpperCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
        byte[] b = teacherSignupCode.toUpperCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(a, b);
    }

    private String uniqueTeacherCode() {
        for (int i = 0; i < TEACHER_CODE_ATTEMPTS; i++) {
            String code = codes.next();
            if (!users.existsByTeacherCode(code)) {
                return code;
            }
        }
        throw new IllegalStateException("Could not generate a unique teacher code");
    }

    private AuthResponse respond(User user) {
        IssuedToken token = jwtService.issue(user);
        return new AuthResponse(token.token(), token.expiresAt().toString(), toProfile(user));
    }

    public static UserProfile toProfile(User user) {
        return new UserProfile(user.getId(), user.getFullName(), user.getUsername(), user.getRole(), user.getTeacherCode());
    }

    private static ApiException invalidCredentials() {
        return ApiException.unauthorized(ErrorCodes.INVALID_CREDENTIALS, "Incorrect username or password.");
    }

    /** Usernames are stored and compared in lower case, so "Meera" and "meera" are the same account. */
    static String normalise(String username) {
        return username.trim().toLowerCase(Locale.ROOT);
    }
}
