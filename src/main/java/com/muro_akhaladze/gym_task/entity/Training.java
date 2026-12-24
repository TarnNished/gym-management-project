package com.muro_akhaladze.gym_task.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.time.LocalDate;

@Entity
@Getter
@Setter
@NoArgsConstructor
public class Training {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private int id;

    @ManyToOne
    @JoinColumn(name = "trainee_id", nullable = false)
    @NotNull(message = "{validation.trainee.required}")
    private Trainee trainee;

    @ManyToOne
    @JoinColumn(name = "trainer_id", nullable = false)
    @NotNull(message = "{validation.trainer.required}")
    private Trainer trainer;

    @ManyToOne
    @JoinColumn(name = "training_type_id", nullable = false)
    @NotNull(message = "{validation.trainingType.required}")
    private TrainingType trainingType;

    @Column(nullable = false, length = 50)
    @NotNull(message = "{validation.trainingName.required}")
    @Size(max = 50, message = "{validation.trainingName.size}")
    private String trainingName;

    @Column(nullable = false)
    @NotNull(message = "{validation.trainingDate.required}")
    private LocalDate trainingDate;

    @Column(nullable = false)
    @NotNull(message = "{validation.trainingDuration.required}")
    @Min(value = 1, message = "{validation.trainingDuration.positive}")
    private Long trainingDuration;
}
