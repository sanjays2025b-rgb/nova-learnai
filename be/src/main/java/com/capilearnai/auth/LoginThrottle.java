package com.capilearnai.auth;

import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Slows down password guessing once the site is reachable from the internet. In-memory, so limits reset when the
 * backend restarts (fine for one server). Failed sign-ins are counted per username on one network address, per
 * username overall, and per network address; registrations per network address. The per-pair limit is the tight one,
 * so a stranger can't lock a student out by guessing from elsewhere; the wider limits stop spreading guesses out.
 * The address-wide limits don't apply to this computer itself (a teacher setting up a class on the laptop, the tests);
 * visitors through the tunnel arrive with their own address (see server.tomcat.remoteip in application.properties).
 */
@Component
public class LoginThrottle {

    static final Duration WINDOW = Duration.ofMinutes(15);
    static final int MAX_FAILS_PER_USER_AND_ADDRESS = 5;
    static final int MAX_FAILS_PER_USER = 20;
    /** High because a whole class can share one school network address. */
    static final int MAX_FAILS_PER_ADDRESS = 100;
    static final Duration REGISTER_WINDOW = Duration.ofHours(1);
    static final int MAX_REGISTRATIONS_PER_ADDRESS = 60;
    static final int MAX_KEYS = 20_000;

    private final Clock clock;
    private final Map<String, Deque<Instant>> events = new ConcurrentHashMap<>();

    public LoginThrottle() {
        this(Clock.systemUTC());
    }

    LoginThrottle(Clock clock) {
        this.clock = clock;
    }

    /** Throws 429 if this sign-in must wait. Call before checking the password. */
    public void checkLogin(String username, String address) {
        String user = key(username);
        Instant now = clock.instant();
        wait(now, "pair:" + user + "|" + address, MAX_FAILS_PER_USER_AND_ADDRESS, WINDOW, "sign-in attempts");
        wait(now, "user:" + user, MAX_FAILS_PER_USER, WINDOW, "sign-in attempts");
        if (!isLocal(address)) {
            wait(now, "addr:" + address, MAX_FAILS_PER_ADDRESS, WINDOW, "sign-in attempts");
        }
    }

    public void loginFailed(String username, String address) {
        String user = key(username);
        Instant now = clock.instant();
        record(now, "pair:" + user + "|" + address, WINDOW);
        record(now, "user:" + user, WINDOW);
        if (!isLocal(address)) {
            record(now, "addr:" + address, WINDOW);
        }
    }

    /** A correct password clears this user's failures from this address. */
    public void loginSucceeded(String username, String address) {
        events.remove("pair:" + key(username) + "|" + address);
    }

    /** Throws 429 if too many accounts were created from this address recently; otherwise counts this one. */
    public void checkRegistration(String address) {
        if (isLocal(address)) {
            return;
        }
        Instant now = clock.instant();
        String k = "reg:" + address;
        wait(now, k, MAX_REGISTRATIONS_PER_ADDRESS, REGISTER_WINDOW, "new accounts");
        record(now, k, REGISTER_WINDOW);
    }

    private void wait(Instant now, String key, int max, Duration window, String what) {
        Deque<Instant> times = events.get(key);
        if (times == null) {
            return;
        }
        synchronized (times) {
            prune(times, now, window);
            if (times.size() >= max) {
                Duration left = Duration.between(now, times.peekFirst().plus(window));
                long minutes = Math.max(1, (left.toSeconds() + 59) / 60);
                throw new ApiException(429, ErrorCodes.TOO_MANY_ATTEMPTS, "Too many " + what + ". Try again in "
                        + minutes + (minutes == 1 ? " minute." : " minutes."));
            }
        }
    }

    private void record(Instant now, String key, Duration window) {
        if (events.size() >= MAX_KEYS) {
            sweep(now);
        }
        Deque<Instant> times = events.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (times) {
            prune(times, now, window);
            times.addLast(now);
        }
    }

    /** Drops expired entries; if an attack still fills the table, start over rather than grow without limit. */
    private void sweep(Instant now) {
        events.entrySet().removeIf(e -> {
            synchronized (e.getValue()) {
                Instant last = e.getValue().peekLast();
                return last == null || last.isBefore(now.minus(REGISTER_WINDOW));
            }
        });
        if (events.size() >= MAX_KEYS) {
            events.clear();
        }
    }

    private static void prune(Deque<Instant> times, Instant now, Duration window) {
        Instant cutoff = now.minus(window);
        while (!times.isEmpty() && !times.peekFirst().isAfter(cutoff)) {
            times.removeFirst();
        }
    }

    static boolean isLocal(String address) {
        return address == null || address.startsWith("127.") || address.equals("::1") || address.equals("0:0:0:0:0:0:0:1");
    }

    private static String key(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }

    int size() {
        return events.size();
    }
}
