package com.muro_akhaladze.gym_task.dto.auth;

import java.util.List;

/** GET /api/v1/auth/me: who is logged in. */
public record CurrentUserResponse(String username, String firstName, String lastName, boolean active,
                                  String profileType, List<String> roles) {
}
