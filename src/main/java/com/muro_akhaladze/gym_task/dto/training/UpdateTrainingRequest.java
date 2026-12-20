package com.muro_akhaladze.gym_task.dto.training;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/** Body of PUT /api/v1/trainings/{id}. Trainee, trainer and type stay the same. */
@Data
public class UpdateTrainingRequest {
    @NotBlank(message = "Training name is required")
    @Size(max = 50, message = "Training name cannot exceed 50 characters")
    private String trainingName;

    @NotNull(message = "Training date is required")
    private LocalDate trainingDate;

    @NotNull(message = "Training duration is required")
    @Positive(message = "Training duration must be a positive number")
    @Max(value = 600, message = "Training duration cannot exceed 600 minutes")
    private Integer trainingDuration;
}
