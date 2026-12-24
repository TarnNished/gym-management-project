package com.muro_akhaladze.gym_task.dto.auth;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class LoginRequest {
    @NotBlank(message = "{validation.username.required}")
    private String username;
    @NotBlank(message = "{validation.password.required}")
    private String password;
}
