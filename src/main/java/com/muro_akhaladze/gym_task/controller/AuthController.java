package com.muro_akhaladze.gym_task.controller;

import com.muro_akhaladze.gym_task.dto.auth.ChangePasswordRequest;
import com.muro_akhaladze.gym_task.dto.auth.CurrentUserResponse;
import com.muro_akhaladze.gym_task.dto.auth.LoginRequest;
import com.muro_akhaladze.gym_task.dto.auth.LoginResponse;
import com.muro_akhaladze.gym_task.dto.common.MessageResponse;
import com.muro_akhaladze.gym_task.i18n.Messages;
import com.muro_akhaladze.gym_task.security.AccessGuard;
import com.muro_akhaladze.gym_task.service.AuthService;
import com.muro_akhaladze.gym_task.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping(value = "/api/v1/auth", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Authentication", description = "Login, current user and password management. "
        + "Every protected endpoint accepts HTTP Basic or 'Authorization: Bearer <token>'. "
        + "Logout: POST /api/v1/auth/logout (handled by Spring Security).")
public class AuthController {

    private final AuthService authService;
    private final UserService userService;
    private final AccessGuard accessGuard;
    private final Messages messages;

    // Constructor injection
    public AuthController(AuthService authService, UserService userService, AccessGuard accessGuard, Messages messages) {
        this.authService = authService;
        this.userService = userService;
        this.accessGuard = accessGuard;
        this.messages = messages;
    }

    @PostMapping(value = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    @SecurityRequirements
    @Operation(summary = "Login (public)",
            description = "Checks username/password against the database and returns a JWT. "
                    + "Use it as 'Authorization: Bearer <token>', or skip this and use HTTP Basic directly. "
                    + "3 wrong passwords from one IP block that username for 5 minutes (429).")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        String token = authService.login(request.getUsername(), request.getPassword(), http.getRemoteAddr());
        return ResponseEntity.ok(new LoginResponse(token, messages.get("status.login.success")));
    }

    @GetMapping("/me")
    @Operation(summary = "Who am I? (protected)", description = "Returns the logged-in user's profile summary")
    public ResponseEntity<CurrentUserResponse> me(Authentication authentication) {
        return ResponseEntity.ok(authService.currentUser(authentication.getName()));
    }

    @PutMapping(value = "/change-password", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Change password", description = "You can only change your own password. "
            + "A wrong current password returns 400 INVALID_CURRENT_PASSWORD.")
    public ResponseEntity<MessageResponse> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                                          Authentication authentication) {
        accessGuard.requireSelf(authentication, request.getUsername());
        userService.updatePassword(request.getUsername(), request.getOldPassword(), request.getNewPassword());
        return ResponseEntity.ok(new MessageResponse(messages.get("status.password.changed")));
    }
}
