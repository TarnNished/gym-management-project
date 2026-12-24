package com.muro_akhaladze.gym_task.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class ChangePasswordRequest {
    @NotBlank(message = "{validation.username.required}")
    private String username;

    @NotBlank(message = "{validation.oldPassword.required}")
    private String oldPassword;

    @NotBlank(message = "{validation.newPassword.required}")
    @Size(min = 8, max = 64, message = "{validation.newPassword.size}")
    private String newPassword;
}
