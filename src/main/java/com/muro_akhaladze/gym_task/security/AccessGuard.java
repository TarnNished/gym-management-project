package com.muro_akhaladze.gym_task.security;

import com.muro_akhaladze.gym_task.exceptions.ApiException;
import com.muro_akhaladze.gym_task.repository.UserRepo;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/** A user may only read or change their own resources. */
@Component
public class AccessGuard {

    private final UserRepo userRepo;

    // Constructor injection
    public AccessGuard(UserRepo userRepo) {
        this.userRepo = userRepo;
    }

    /** 404 if the user does not exist, 403 if it is someone else. */
    public void requireSelf(Authentication authentication, String username) {
        if (!userRepo.existsByUserName(username)) {
            throw new ApiException("NOT_FOUND", "User '" + username + "' not found", HttpStatus.NOT_FOUND);
        }
        if (authentication == null || !authentication.getName().equals(username)) {
            throw new ApiException("FORBIDDEN", "You can only access your own profile", HttpStatus.FORBIDDEN);
        }
    }
}
