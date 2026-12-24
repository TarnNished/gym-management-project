package com.muro_akhaladze.gym_task.controller;

import com.muro_akhaladze.gym_task.dto.user.PhotoResponse;
import com.muro_akhaladze.gym_task.dto.user.PhotoUploadRequest;
import com.muro_akhaladze.gym_task.dto.user.PhotoUploadResponse;
import com.muro_akhaladze.gym_task.i18n.Messages;
import com.muro_akhaladze.gym_task.security.AccessGuard;
import com.muro_akhaladze.gym_task.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Profile photos, sent and returned as base64 inside JSON (like every other endpoint, JSON only). */
@RestController
@RequestMapping(value = "/api/v1/users", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "User photos", description = "Profile photo upload / download as base64 in JSON")
public class UserController {
    private final UserService userService;
    private final AccessGuard accessGuard;
    private final Messages messages;

    // Constructor injection
    public UserController(UserService userService, AccessGuard accessGuard, Messages messages) {
        this.messages = messages;
        this.userService = userService;
        this.accessGuard = accessGuard;
    }

    @PostMapping(value = "/{username}/photo", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Upload or replace your profile photo",
            description = "JSON body {fileName, contentType, contentBase64}. JPEG/PNG/WEBP/GIF only (checked by the "
                    + "file's first bytes), max 5 MB. The file is saved on disk; its name is stored in the users table.")
    public ResponseEntity<PhotoUploadResponse> uploadPhoto(@PathVariable String username,
                                                           @Valid @RequestBody PhotoUploadRequest request,
                                                           Authentication authentication) {
        accessGuard.requireSelf(authentication, username);
        PhotoUploadResponse body = userService.updatePhoto(username, request);
        body.setMessage(messages.get("status.photo.uploaded"));
        return ResponseEntity.ok(body);
    }

    @GetMapping("/{username}/photo")
    @Operation(summary = "Get a profile photo (any logged-in user)",
            description = "Returns {username, fileName, contentType, size, contentBase64}. 404 if the user has no photo.")
    public ResponseEntity<PhotoResponse> getPhoto(@PathVariable String username) {
        return ResponseEntity.ok(userService.loadPhoto(username));
    }

    @DeleteMapping("/{username}/photo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete your profile photo")
    public ResponseEntity<Void> deletePhoto(@PathVariable String username, Authentication authentication) {
        accessGuard.requireSelf(authentication, username);
        userService.deletePhoto(username);
        return ResponseEntity.noContent().build();
    }
}
