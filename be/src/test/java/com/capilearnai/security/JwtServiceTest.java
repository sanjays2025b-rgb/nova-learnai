package com.capilearnai.security;

import com.capilearnai.config.AppProperties;
import com.capilearnai.support.Fixtures;
import com.capilearnai.user.Role;
import com.capilearnai.user.User;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "test-secret-that-is-long-enough-for-hs256-signing";

    private static JwtService service(String secret, long minutes) {
        return new JwtService(new AppProperties(new AppProperties.Jwt(secret, minutes), null, null));
    }

    @Test
    void issuedTokenVerifiesToSamePrincipal() {
        User user = Fixtures.student(7, "Ravi");
        JwtService jwt = service(SECRET, 60);

        AuthenticatedUser principal = jwt.verify(jwt.issue(user).token());

        assertThat(principal.id()).isEqualTo(7L);
        assertThat(principal.username()).isEqualTo("ravi");
        assertThat(principal.role()).isEqualTo(Role.STUDENT);
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        String token = service(SECRET, 60).issue(Fixtures.student(7, "Ravi")).token();
        JwtService other = service("another-secret-that-is-also-long-enough-for-hs256", 60);
        assertThatThrownBy(() -> other.verify(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void tamperedTokenIsRejected() {
        JwtService jwt = service(SECRET, 60);
        String token = jwt.issue(Fixtures.student(7, "Ravi")).token();
        // Replace the payload with one claiming a different user id; the signature no longer matches.
        String[] parts = token.split("\\.");
        String forgedPayload = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"sub\":\"8\",\"role\":\"STUDENT\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String tampered = parts[0] + "." + forgedPayload + "." + parts[2];
        assertThatThrownBy(() -> jwt.verify(tampered)).isInstanceOf(JwtException.class);
    }

    @Test
    void shortSecretIsRefusedAtStartup() {
        assertThatThrownBy(() -> service("too-short", 60)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void blankSecretFallsBackToRandomKey() {
        JwtService a = service("", 60);
        JwtService b = service("", 60);
        String token = a.issue(Fixtures.student(1, "A")).token();
        assertThat(a.verify(token).id()).isEqualTo(1L);
        assertThatThrownBy(() -> b.verify(token)).isInstanceOf(JwtException.class);
    }
}
