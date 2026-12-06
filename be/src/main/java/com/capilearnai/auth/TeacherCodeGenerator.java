package com.capilearnai.auth;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;

/**
 * Generates shareable teacher codes such as {@code T-K7P2QX}.
 * The alphabet leaves out look-alike characters (0/O, 1/I/L) so codes are easy to read aloud and type.
 */
@Component
public class TeacherCodeGenerator {

    static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    static final int LENGTH = 6;

    private final SecureRandom random = new SecureRandom();

    public String next() {
        StringBuilder sb = new StringBuilder("T-");
        for (int i = 0; i < LENGTH; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }
}
