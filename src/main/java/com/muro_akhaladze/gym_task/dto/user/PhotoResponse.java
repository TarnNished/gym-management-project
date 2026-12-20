package com.muro_akhaladze.gym_task.dto.user;

/** GET /api/v1/users/{username}/photo: the stored image as base64 inside JSON. */
public record PhotoResponse(String username, String fileName, String contentType, long size, String contentBase64) {
}
