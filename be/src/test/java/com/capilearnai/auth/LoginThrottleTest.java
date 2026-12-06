package com.capilearnai.auth;

import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class LoginThrottleTest {

    /** A clock the test moves by hand. */
    static final class TestClock extends Clock {
        Instant now = Instant.parse("2026-12-06T09:00:00Z");

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }
    }

    private final TestClock clock = new TestClock();
    private final LoginThrottle throttle = new LoginThrottle(clock);

    private void fail(String user, String address, int times) {
        for (int i = 0; i < times; i++) {
            throttle.checkLogin(user, address);
            throttle.loginFailed(user, address);
        }
    }

    @Test
    void fiveWrongPasswordsFromOneAddressMakeThatUserWait() {
        fail("Asha", "203.0.113.5", 5);
        ApiException e = catchThrowableOfType(ApiException.class, () -> throttle.checkLogin("asha", "203.0.113.5"));
        assertThat(e.getStatus()).isEqualTo(429);
        assertThat(e.getCode()).isEqualTo(ErrorCodes.TOO_MANY_ATTEMPTS);
        assertThat(e.getMessage()).isEqualTo("Too many sign-in attempts. Try again in 15 minutes.");

        // Someone else can't lock Asha out from their own network, and others on her network can still sign in.
        assertThatCode(() -> throttle.checkLogin("asha", "198.51.100.7")).doesNotThrowAnyException();
        assertThatCode(() -> throttle.checkLogin("ravi", "203.0.113.5")).doesNotThrowAnyException();

        clock.advance(Duration.ofMinutes(14));
        assertThat(catchThrowableOfType(ApiException.class, () -> throttle.checkLogin("asha", "203.0.113.5")).getMessage())
                .endsWith("in 1 minute.");
        clock.advance(Duration.ofMinutes(1));
        assertThatCode(() -> throttle.checkLogin("asha", "203.0.113.5")).doesNotThrowAnyException();
    }

    @Test
    void aCorrectPasswordClearsThatUsersFailures() {
        fail("asha", "203.0.113.5", 4);
        throttle.loginSucceeded("ASHA", "203.0.113.5");
        fail("asha", "203.0.113.5", 4);
        assertThatCode(() -> throttle.checkLogin("asha", "203.0.113.5")).doesNotThrowAnyException();
    }

    @Test
    void guessesSpreadOverManyAddressesStillStopAtTwentyPerUser() {
        for (int i = 0; i < 20; i++) {
            fail("asha", "198.51.100." + i, 1);
        }
        assertThat(catchThrowableOfType(ApiException.class, () -> throttle.checkLogin("asha", "192.0.2.99")).getStatus())
                .isEqualTo(429);
    }

    @Test
    void oneAddressGuessingManyUsersIsStoppedAtAHundredFailures() {
        for (int i = 0; i < 100; i++) {
            fail("user" + i, "203.0.113.5", 1);
        }
        assertThat(catchThrowableOfType(ApiException.class, () -> throttle.checkLogin("newuser", "203.0.113.5")).getStatus())
                .isEqualTo(429);
        assertThatCode(() -> throttle.checkLogin("newuser", "203.0.113.6")).doesNotThrowAnyException();
    }

    @Test
    void registrationsPerAddressAreLimitedPerHour() {
        for (int i = 0; i < LoginThrottle.MAX_REGISTRATIONS_PER_ADDRESS; i++) {
            throttle.checkRegistration("203.0.113.5");
        }
        ApiException e = catchThrowableOfType(ApiException.class, () -> throttle.checkRegistration("203.0.113.5"));
        assertThat(e.getMessage()).isEqualTo("Too many new accounts. Try again in 60 minutes.");
        clock.advance(Duration.ofHours(1));
        assertThatCode(() -> throttle.checkRegistration("203.0.113.5")).doesNotThrowAnyException();
    }

    @Test
    void memoryStaysBoundedUnderAFlood() {
        for (int i = 0; i < LoginThrottle.MAX_KEYS + 500; i++) {
            throttle.loginFailed("u" + i, "a" + i);
        }
        assertThat(throttle.size()).isLessThanOrEqualTo(LoginThrottle.MAX_KEYS + 3);
    }

    @Test
    void thisComputerIsNotLimitedByAddressButItsUsersStillAre() {
        for (int i = 0; i < 200; i++) {
            throttle.checkRegistration("127.0.0.1");
            fail("user" + i, "127.0.0.1", 1);
        }
        assertThatCode(() -> throttle.checkLogin("someone", "127.0.0.1")).doesNotThrowAnyException();
        assertThatCode(() -> throttle.checkRegistration("0:0:0:0:0:0:0:1")).doesNotThrowAnyException();
        fail("asha", "127.0.0.1", 5);
        assertThat(catchThrowableOfType(ApiException.class, () -> throttle.checkLogin("asha", "127.0.0.1")).getStatus())
                .isEqualTo(429);
    }
}
