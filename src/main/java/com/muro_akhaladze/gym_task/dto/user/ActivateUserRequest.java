package com.muro_akhaladze.gym_task.dto.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class ActivateUserRequest {
    @NotNull(message = "{validation.isActive.required}")
    private Boolean isActive;
}
