package com.muro_akhaladze.gym_task.dto.trainer;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class TrainerUpdateRequest {
    @NotBlank(message = "{validation.firstName.required}")
    @Size(max = 50, message = "{validation.firstName.size}")
    @Pattern(regexp = "[^\\p{Cc}\\p{Zl}\\p{Zp}]*", message = "{validation.noControlChars}")
    private String firstName;

    @NotBlank(message = "{validation.lastName.required}")
    @Size(max = 50, message = "{validation.lastName.size}")
    @Pattern(regexp = "[^\\p{Cc}\\p{Zl}\\p{Zp}]*", message = "{validation.noControlChars}")
    private String lastName;

    @NotBlank(message = "{validation.specialization.required}")
    private String specialization;

    @NotNull(message = "{validation.isActive.required}")
    private Boolean isActive;
}
