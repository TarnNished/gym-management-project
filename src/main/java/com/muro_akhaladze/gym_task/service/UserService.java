package com.muro_akhaladze.gym_task.service;

import com.muro_akhaladze.gym_task.dto.user.PhotoResponse;
import com.muro_akhaladze.gym_task.dto.user.PhotoUploadRequest;
import com.muro_akhaladze.gym_task.dto.user.PhotoUploadResponse;
import com.muro_akhaladze.gym_task.entity.User;
import com.muro_akhaladze.gym_task.exceptions.ApiException;
import com.muro_akhaladze.gym_task.logging.SecurityAudit;
import com.muro_akhaladze.gym_task.repository.UserRepo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.Base64;

@Service
@Slf4j
public class UserService {

    private static final String PASSWORD_CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    private static final int PASSWORD_LENGTH = 10;

    private final UserRepo userRepo;
    private final PasswordEncoder passwordEncoder;
    private final FileStorageService fileStorageService;
    private final SecureRandom random = new SecureRandom();

    // Constructor injection
    public UserService(UserRepo userRepo, PasswordEncoder passwordEncoder, FileStorageService fileStorageService) {
        this.userRepo = userRepo;
        this.passwordEncoder = passwordEncoder;
        this.fileStorageService = fileStorageService;
    }

    /**
     * Builds a new (not yet saved) user with a unique "First.Last" username and
     * a BCrypt-hashed version of {@code rawPassword}.
     */
    public User newUser(String firstName, String lastName, String rawPassword) {
        User user = new User();
        user.setFirstName(firstName.trim());
        user.setLastName(lastName.trim());
        user.setUserName(generateUserName(firstName, lastName));
        user.setPassword(passwordEncoder.encode(rawPassword));
        user.setActive(true);
        return user;
    }

    public String generateUserName(String firstName, String lastName) {
        if (firstName == null || lastName == null || firstName.isBlank() || lastName.isBlank()) {
            throw new ApiException("VALIDATION_FAILURE", HttpStatus.BAD_REQUEST, "error.user.namesRequired");
        }
        String base = firstName.trim() + "." + lastName.trim();
        String candidate = base;
        int i = 1;
        while (userRepo.existsByUserName(candidate)) {
            candidate = base + i++;
        }
        return candidate;
    }

    public String generatePassword() {
        StringBuilder password = new StringBuilder(PASSWORD_LENGTH);
        for (int i = 0; i < PASSWORD_LENGTH; i++) {
            password.append(PASSWORD_CHARS.charAt(random.nextInt(PASSWORD_CHARS.length())));
        }
        return password.toString();
    }

    @Transactional(readOnly = true)
    public boolean hasAnyUsers() {
        return userRepo.count() > 0;
    }

    /** Creates an administrator account (not a trainee or trainer) unless that username exists. */
    @Transactional
    public void createAdminIfMissing(String firstName, String lastName, String rawPassword) {
        if (userRepo.existsByUserName(firstName + "." + lastName)) {
            return;
        }
        User admin = newUser(firstName, lastName, rawPassword);
        admin.setAdmin(true);
        userRepo.save(admin);
        SecurityAudit.info("ADMIN_CREATED", "user={}", admin.getUsername());
    }

    @Transactional(readOnly = true)
    public User getByUsername(String username) {
        return userRepo.findByUsername(username)
                .orElseThrow(() -> new ApiException("NOT_FOUND", HttpStatus.NOT_FOUND, "error.user.notFound", username));
    }

    @Transactional
    public void updateUserActivationStatus(String username, boolean isActive) {
        User user = getByUsername(username);
        user.setActive(isActive);
        log.info("User {} active={}", username, isActive);
        SecurityAudit.info(isActive ? "USER_ACTIVATED" : "USER_DEACTIVATED", "user={}", username);
    }

    @Transactional
    public void updatePassword(String username, String currentPassword, String newPassword) {
        User user = getByUsername(username);
        if (!passwordEncoder.matches(currentPassword, user.getPassword())) {
            SecurityAudit.warn("PASSWORD_CHANGE_FAILURE", "user={} reason=wrong current password", username);
            throw new ApiException("INVALID_CURRENT_PASSWORD", HttpStatus.BAD_REQUEST, "error.password.currentIncorrect");
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setTokensRevokedAt(System.currentTimeMillis()); // old JWTs stop working
        SecurityAudit.info("PASSWORD_CHANGED", "user={} (previous tokens revoked)", username);
    }

    /** Invalidates every JWT issued to this user so far (used by logout). */
    @Transactional
    public void revokeTokens(String username) {
        getByUsername(username).setTokensRevokedAt(System.currentTimeMillis());
        SecurityAudit.info("TOKENS_REVOKED", "user={}", username);
    }

    /** Stores the uploaded photo on disk and saves its file name in the users table. */
    @Transactional
    public PhotoUploadResponse updatePhoto(String username, PhotoUploadRequest request) {
        User user = getByUsername(username);
        byte[] content = decodeBase64(request.getContentBase64());
        String storedName = fileStorageService.store(content, request.getContentType(), request.getFileName());
        String oldPhoto = user.getPhotoPath();
        user.setPhotoPath(storedName);
        userRepo.save(user);
        if (oldPhoto != null) {
            fileStorageService.delete(oldPhoto);
        }
        log.info("Photo for {} stored as {}", username, storedName);
        return new PhotoUploadResponse(
                username,
                storedName,
                request.getFileName(),
                request.getContentType(),
                content.length,
                "/api/v1/users/" + username + "/photo");
    }

    @Transactional(readOnly = true)
    public PhotoResponse loadPhoto(String username) {
        log.debug("Reading photo of {}", username);
        User user = getByUsername(username);
        if (user.getPhotoPath() == null) {
            throw new ApiException("NOT_FOUND", HttpStatus.NOT_FOUND, "error.photo.notFound", username);
        }
        byte[] content = fileStorageService.read(user.getPhotoPath());
        return new PhotoResponse(username, user.getPhotoPath(), fileStorageService.contentTypeOf(user.getPhotoPath()),
                content.length, Base64.getEncoder().encodeToString(content));
    }

    /** Decodes base64, also accepting a "data:image/png;base64," prefix. */
    private static byte[] decodeBase64(String value) {
        String data = value.contains(",") && value.startsWith("data:") ? value.substring(value.indexOf(',') + 1) : value;
        try {
            return Base64.getDecoder().decode(data.replaceAll("\\s", ""));
        } catch (IllegalArgumentException e) {
            throw new ApiException("INVALID_BASE64", HttpStatus.BAD_REQUEST, "error.photo.invalidBase64");
        }
    }

    @Transactional
    public void deletePhoto(String username) {
        User user = getByUsername(username);
        if (user.getPhotoPath() != null) {
            fileStorageService.delete(user.getPhotoPath());
            user.setPhotoPath(null);
            log.info("Deleted photo of {}", username);
        }
    }
}
