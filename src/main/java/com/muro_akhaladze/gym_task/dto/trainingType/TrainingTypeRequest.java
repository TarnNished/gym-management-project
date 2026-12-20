package com.muro_akhaladze.gym_task.dto.trainingType;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Body of POST/PUT /api/v1/training-types. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TrainingTypeRequest {
    @NotBlank(message = "Name is required")
    @Size(max = 50, message = "Name cannot exceed 50 characters")
    private String name;
}
