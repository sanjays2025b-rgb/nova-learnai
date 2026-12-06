package com.capilearnai.auth;

import com.capilearnai.auth.dto.AuthDtos.AuthResponse;
import com.capilearnai.auth.dto.AuthDtos.LoginRequest;
import com.capilearnai.auth.dto.AuthDtos.RegisterRequest;
import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.config.AppProperties;
import com.capilearnai.security.JwtService;
import com.capilearnai.user.Role;
import com.capilearnai.user.User;
import com.capilearnai.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthServiceTest {

    private final UserRepository users = mock(UserRepository.class);
    private final TeacherCodeGenerator codes = mock(TeacherCodeGenerator.class);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private AuthService service;

    @BeforeEach
    void setUp() {
        JwtService jwt = new JwtService(new AppProperties(
                new AppProperties.Jwt("unit-test-secret-unit-test-secret-0123456789", 60), null, null));
        service = new AuthService(users, encoder, jwt, codes);
        when(users.saveAndFlush(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            ReflectionTestUtils.setField(u, "id", 7L);
            return u;
        });
    }

    @Test
    void teacherRegistrationGetsAUniqueTeacherCode() {
        when(codes.next()).thenReturn("T-AAAAAA", "T-BBBBBB");
        when(users.existsByTeacherCode("T-AAAAAA")).thenReturn(true); // collision -> retry

        AuthResponse response = service.register(new RegisterRequest("Meera", " Meera.Iyer ", "secret123", Role.TEACHER));

        assertThat(response.user().role()).isEqualTo(Role.TEACHER);
        assertThat(response.user().teacherCode()).isEqualTo("T-BBBBBB");
        assertThat(response.user().username()).isEqualTo("meera.iyer");
        assertThat(response.token()).isNotBlank();
    }

    @Test
    void studentRegistrationHasNoTeacherCode() {
        AuthResponse response = service.register(new RegisterRequest("Arjun", "arjun", "secret123", Role.STUDENT));
        assertThat(response.user().teacherCode()).isNull();
        verify(codes, never()).next();
    }

    @Test
    void oneAccountPerUsernameAcrossBothPortals() {
        when(users.existsByUsername("meera")).thenReturn(true);
        ApiException ex = catchThrowableOfType(ApiException.class,
                () -> service.register(new RegisterRequest("Meera", "MEERA", "secret123", Role.STUDENT)));
        assertThat(ex.getStatus()).isEqualTo(409);
        assertThat(ex.getCode()).isEqualTo(ErrorCodes.USERNAME_TAKEN);
        assertThat(ex.getMessage()).contains("meera");
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void signingInThroughTheWrongPortalIsRefused() {
        User teacher = User.teacher("Meera", "meera", encoder.encode("secret123"), "T-AAAAAA");
        when(users.findByUsername("meera")).thenReturn(Optional.of(teacher));

        ApiException ex = catchThrowableOfType(ApiException.class,
                () -> service.login(new LoginRequest("Meera", "secret123", Role.STUDENT)));
        assertThat(ex.getCode()).isEqualTo(ErrorCodes.WRONG_PORTAL);
        assertThat(ex.getMessage()).contains("teacher portal");

        assertThat(service.login(new LoginRequest(" meera ", "secret123", Role.TEACHER)).user().teacherCode())
                .isEqualTo("T-AAAAAA");
    }

    @Test
    void wrongPasswordDoesNotRevealThePortal() {
        User teacher = User.teacher("Meera", "meera", encoder.encode("secret123"), "T-AAAAAA");
        when(users.findByUsername("meera")).thenReturn(Optional.of(teacher));
        ApiException ex = catchThrowableOfType(ApiException.class,
                () -> service.login(new LoginRequest("meera", "wrong-pass", Role.STUDENT)));
        assertThat(ex.getCode()).isEqualTo(ErrorCodes.INVALID_CREDENTIALS);
    }

    @Test
    void teacherCodesUseReadableAlphabet() {
        TeacherCodeGenerator real = new TeacherCodeGenerator();
        for (int i = 0; i < 200; i++) {
            assertThat(real.next()).matches("T-[A-HJKMNP-Z2-9]{6}");
        }
    }

    @Test
    void teacherSignupCodeIsRequiredWhenConfigured() {
        JwtService jwt = new JwtService(new AppProperties(
                new AppProperties.Jwt("unit-test-secret-unit-test-secret-0123456789", 60), null, null));
        AuthService guarded = new AuthService(users, encoder, jwt, codes, " K7PM-2QXH ");
        when(codes.next()).thenReturn("T-CCCCCC");
        assertThat(guarded.options().teacherSignupCodeRequired()).isTrue();
        assertThat(service.options().teacherSignupCodeRequired()).isFalse();

        ApiException missing = catchThrowableOfType(ApiException.class,
                () -> guarded.register(new RegisterRequest("Meera", "meera", "secret123", Role.TEACHER)));
        assertThat(missing.getStatus()).isEqualTo(403);
        assertThat(missing.getCode()).isEqualTo(ErrorCodes.TEACHER_SIGNUP_CODE);
        assertThat(missing.getMessage()).startsWith("Enter the teacher sign-up code");

        ApiException wrong = catchThrowableOfType(ApiException.class,
                () -> guarded.register(new RegisterRequest("Meera", "meera", "secret123", Role.TEACHER, "K7PM-2QXX")));
        assertThat(wrong.getMessage()).contains("not right");
        verify(users, never()).saveAndFlush(any(User.class));

        // Case and surrounding spaces don't matter; students never need it.
        assertThat(guarded.register(new RegisterRequest("Meera", "meera", "secret123", Role.TEACHER, " k7pm-2qxh"))
                .user().role()).isEqualTo(Role.TEACHER);
        assertThat(guarded.register(new RegisterRequest("Arjun", "arjun", "secret123", Role.STUDENT))
                .user().role()).isEqualTo(Role.STUDENT);
    }
}
