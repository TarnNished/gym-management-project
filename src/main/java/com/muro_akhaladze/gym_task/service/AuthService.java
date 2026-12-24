package com.muro_akhaladze.gym_task.service;

import com.muro_akhaladze.gym_task.dto.auth.CurrentUserResponse;
import com.muro_akhaladze.gym_task.entity.User;
import com.muro_akhaladze.gym_task.exceptions.ApiException;
import com.muro_akhaladze.gym_task.logging.SecurityAudit;
import com.muro_akhaladze.gym_task.monitoring.CustomMetrics;
import com.muro_akhaladze.gym_task.repository.TraineeRepo;
import com.muro_akhaladze.gym_task.repository.TrainerRepo;
import com.muro_akhaladze.gym_task.repository.UserRepo;
import com.muro_akhaladze.gym_task.security.JwtService;
import com.muro_akhaladze.gym_task.security.LoginAttemptService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Login business logic: brute-force lockout, credential check and JWT creation. */
@Service
@Slf4j
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final LoginAttemptService loginAttemptService;
    private final CustomMetrics metrics;
    private final UserRepo userRepo;
    private final TraineeRepo traineeRepo;
    private final TrainerRepo trainerRepo;

    // Constructor injection
    public AuthService(AuthenticationManager authenticationManager,
                       JwtService jwtService,
                       LoginAttemptService loginAttemptService,
                       CustomMetrics metrics,
                       UserRepo userRepo,
                       TraineeRepo traineeRepo,
                       TrainerRepo trainerRepo) {
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.loginAttemptService = loginAttemptService;
        this.metrics = metrics;
        this.userRepo = userRepo;
        this.traineeRepo = traineeRepo;
        this.trainerRepo = trainerRepo;
    }

    /**
     * Checks the credentials (against the database, BCrypt) and returns a signed JWT.
     *
     * @throws ApiException 429 when this username is locked for this IP, 401 when the username/password is wrong
     */
    public String login(String username, String password, String clientIp) {
        if (loginAttemptService.isBlocked(username, clientIp)) {
            SecurityAudit.warn("LOGIN_BLOCKED", "user={} ip={} method=JWT", username, clientIp);
            throw new ApiException("TOO_MANY_ATTEMPTS", HttpStatus.TOO_MANY_REQUESTS, "error.auth.tooManyAttempts");
        }

        Authentication auth;
        try {
            auth = authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(username, password));
        } catch (AuthenticationException ex) {
            boolean locked = loginAttemptService.loginFailed(username, clientIp);
            SecurityAudit.warn("LOGIN_FAILURE", "user={} ip={} method=JWT reason={}", username, clientIp, ex.getClass().getSimpleName());
            if (locked) {
                SecurityAudit.warn("ACCOUNT_LOCKED", "user={} ip={} minutes=5 failedAttempts={}", username, clientIp, LoginAttemptService.MAX_ATTEMPTS);
            }
            throw new ApiException("INVALID_CREDENTIALS", HttpStatus.UNAUTHORIZED, "error.auth.invalidCredentials");
        }

        loginAttemptService.loginSucceeded(username, clientIp);
        metrics.countLoginSuccess();
        SecurityAudit.info("LOGIN_SUCCESS", "user={} ip={} method=JWT", username, clientIp);
        return jwtService.generateToken((UserDetails) auth.getPrincipal());
    }

    /** Details of the logged-in user, for GET /api/v1/auth/me. */
    @Transactional(readOnly = true)
    public CurrentUserResponse currentUser(String username) {
        User user = userRepo.findByUsername(username)
                .orElseThrow(() -> new ApiException("NOT_FOUND", HttpStatus.NOT_FOUND, "error.user.notFound", username));
        String profileType = traineeRepo.findByUserUserName(username).isPresent() ? "TRAINEE"
                : trainerRepo.findByUserUserName(username).isPresent() ? "TRAINER"
                : user.isAdmin() ? "ADMIN" : "USER";
        return new CurrentUserResponse(user.getUsername(), user.getFirstName(), user.getLastName(), user.isActive(),
                profileType, user.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList());
    }
}
