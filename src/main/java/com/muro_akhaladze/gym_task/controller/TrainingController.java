package com.muro_akhaladze.gym_task.controller;

import com.muro_akhaladze.gym_task.dto.training.AddTrainingRequest;
import com.muro_akhaladze.gym_task.dto.training.TrainingResponse;
import com.muro_akhaladze.gym_task.dto.training.UpdateTrainingRequest;
import com.muro_akhaladze.gym_task.service.TrainingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping(value = "/api/v1/trainings", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Training Operations", description = "CRUD for trainings; only the trainee or trainer of a training can see or change it")
public class TrainingController {
    private final TrainingService trainingService;

    // Constructor injection
    public TrainingController(TrainingService trainingService) {
        this.trainingService = trainingService;
    }

    @GetMapping
    @Operation(summary = "List my trainings (as trainee or trainer), paged and sorted",
            description = "Paging: page, size, sort=field,asc|desc (fields: trainingDate, trainingName, trainingDuration, trainingType)")
    public ResponseEntity<PagedModel<TrainingResponse>> getMyTrainings(
            @ParameterObject @PageableDefault(size = 10, sort = "trainingDate", direction = Sort.Direction.DESC) Pageable pageable,
            Authentication authentication) {
        return ResponseEntity.ok(new PagedModel<>(trainingService.getMyTrainings(authentication.getName(), pageable)));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a new training (caller must be the trainee or the trainer)",
            description = "The training type is taken from the trainer's specialization. Both users must be active (else 409).")
    public ResponseEntity<TrainingResponse> addTraining(@Valid @RequestBody AddTrainingRequest request,
                                                        Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(trainingService.createTraining(request, authentication.getName()));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a training by id (caller must be the trainee or the trainer)")
    public ResponseEntity<TrainingResponse> getTraining(@PathVariable int id, Authentication authentication) {
        return ResponseEntity.ok(trainingService.getTraining(id, authentication.getName()));
    }

    @PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Update a training's name, date and duration (caller must be the trainee or the trainer)")
    public ResponseEntity<TrainingResponse> updateTraining(@PathVariable int id,
                                                           @Valid @RequestBody UpdateTrainingRequest request,
                                                           Authentication authentication) {
        return ResponseEntity.ok(trainingService.updateTraining(id, request, authentication.getName()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a training (caller must be the trainee or the trainer)")
    public ResponseEntity<Void> deleteTraining(@PathVariable int id, Authentication authentication) {
        trainingService.deleteTraining(id, authentication.getName());
        return ResponseEntity.noContent().build();
    }
}
