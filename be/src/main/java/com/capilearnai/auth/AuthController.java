package com.capilearnai.auth;

import com.capilearnai.auth.dto.AuthDtos.AuthOptions;
import com.capilearnai.auth.dto.AuthDtos.AuthResponse;
import com.capilearnai.auth.dto.AuthDtos.LoginRequest;
import com.capilearnai.auth.dto.AuthDtos.RegisterRequest;
import com.capilearnai.auth.dto.AuthDtos.UserProfile;
import com.capilearnai.common.ApiResponse;
import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.security.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final LoginThrottle throttle;

    public AuthController(AuthService authService, LoginThrottle throttle) {
        this.authService = authService;
        this.throttle = throttle;
    }

    @GetMapping("/options")
    public ApiResponse<AuthOptions> options() {
        return ApiResponse.ok(authService.options());
    }

    /**
     * The client's address. Behind the Cloudflare tunnel this is the visitor's address: Tomcat takes it from
     * X-Forwarded-For, but only when the connection comes from this computer (server.tomcat.remoteip settings).
     */
    @PostMapping("/register")
    public ResponseEntity<ApiResponse<AuthResponse>> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
        throttle.checkRegistration(http.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(authService.register(request)));
    }

    @PostMapping("/login")
    public ApiResponse<AuthResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        String address = http.getRemoteAddr();
        throttle.checkLogin(request.username(), address);
        AuthResponse response;
        try {
            response = authService.login(request);
        } catch (ApiException e) {
            if (ErrorCodes.INVALID_CREDENTIALS.equals(e.getCode())) {
                throttle.loginFailed(request.username(), address);
            }
            throw e;
        }
        throttle.loginSucceeded(request.username(), address);
        return ApiResponse.ok(response);
    }

    @GetMapping("/me")
    public ApiResponse<UserProfile> me(@AuthenticationPrincipal AuthenticatedUser user) {
        return ApiResponse.ok(authService.profile(user.id()));
    }
}
