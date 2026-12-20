package com.muro_akhaladze.gym_task.controller;

import com.muro_akhaladze.gym_task.dto.trainingType.TrainingTypeDto;
import com.muro_akhaladze.gym_task.dto.trainingType.TrainingTypeRequest;
import com.muro_akhaladze.gym_task.service.TrainingTypeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping(value = "/api/v1/training-types", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Training type Operations", description = "CRUD for training types (reading is public, changes need ROLE_ADMIN)")
public class TrainingTypeController {
    private final TrainingTypeService trainingTypeService;

    // Constructor injection
    public TrainingTypeController(TrainingTypeService trainingTypeService) {
        this.trainingTypeService = trainingTypeService;
    }

    @GetMapping
    @SecurityRequirements
    @Operation(summary = "Get all training types (public)")
    public ResponseEntity<List<TrainingTypeDto>> getAllTrainingTypes() {
        return ResponseEntity.ok(trainingTypeService.getAll());
    }

    @GetMapping("/{id}")
    @SecurityRequirements
    @Operation(summary = "Get a training type by id (public)")
    public ResponseEntity<TrainingTypeDto> getTrainingType(@PathVariable int id) {
        return ResponseEntity.ok(trainingTypeService.getById(id));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a training type", description = "Admin only (ROLE_ADMIN). Names are unique (case-insensitive), a duplicate returns 409.")
    public ResponseEntity<TrainingTypeDto> createTrainingType(@Valid @RequestBody TrainingTypeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(trainingTypeService.create(request));
    }

    @PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Rename a training type", description = "Admin only (ROLE_ADMIN). 404 if the id does not exist, 409 if the name is taken.")
    public ResponseEntity<TrainingTypeDto> updateTrainingType(@PathVariable int id,
                                                              @Valid @RequestBody TrainingTypeRequest request) {
        return ResponseEntity.ok(trainingTypeService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a training type", description = "Admin only (ROLE_ADMIN). 409 while trainers or trainings still use it.")
    public ResponseEntity<Void> deleteTrainingType(@PathVariable int id) {
        trainingTypeService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
