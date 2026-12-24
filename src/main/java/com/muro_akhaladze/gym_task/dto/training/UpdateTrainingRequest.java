package com.muro_akhaladze.gym_task.dto.training;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/** Body of PUT /api/v1/trainings/{id}. Trainee, trainer and type stay the same. */
@Data
public class UpdateTrainingRequest {
    @NotBlank(message = "{validation.trainingName.required}")
    @Size(max = 50, message = "{validation.trainingName.size}")
    @Pattern(regexp = "[^\\p{Cc}\\p{Zl}\\p{Zp}]*", message = "{validation.noControlChars}")
    private String trainingName;

    @NotNull(message = "{validation.trainingDate.required}")
    private LocalDate trainingDate;

    @NotNull(message = "{validation.trainingDuration.required}")
    @Positive(message = "{validation.trainingDuration.positive}")
    @Max(value = 600, message = "{validation.trainingDuration.max}")
    private Integer trainingDuration;
}
