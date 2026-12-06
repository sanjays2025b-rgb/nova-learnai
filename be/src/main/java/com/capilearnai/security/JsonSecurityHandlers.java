package com.capilearnai.security;

import com.capilearnai.common.error.ErrorCodes;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/** 401 and 403 responses in the standard API envelope, written without a JSON library. */
public final class JsonSecurityHandlers {

    private JsonSecurityHandlers() {
    }

    public static AuthenticationEntryPoint unauthorized() {
        return (request, response, ex) -> write(response, HttpServletResponse.SC_UNAUTHORIZED,
                ErrorCodes.UNAUTHORIZED, "Sign in to continue. Your session may have expired.");
    }

    public static AccessDeniedHandler forbidden() {
        return (request, response, ex) -> write(response, HttpServletResponse.SC_FORBIDDEN,
                ErrorCodes.FORBIDDEN, "You do not have permission to access this resource.");
    }

    private static void write(HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        // code and message are constants without characters that need JSON escaping
        response.getWriter().write("{\"success\":false,\"data\":null,\"error\":{\"code\":\"" + code
                + "\",\"message\":\"" + message + "\",\"fieldErrors\":{}},\"timestamp\":\"" + Instant.now() + "\"}");
    }
}
