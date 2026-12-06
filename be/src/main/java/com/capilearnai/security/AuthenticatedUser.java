package com.capilearnai.security;

import com.capilearnai.user.Role;

/**
 * The principal placed in the security context for an authenticated request.
 * Controllers receive it via {@code @AuthenticationPrincipal}; every student-scoped
 * query uses {@link #id()} from here, never an id supplied by the client.
 */
public record AuthenticatedUser(Long id, String username, String fullName, Role role) {
}
