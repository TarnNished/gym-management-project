package com.muro_akhaladze.gym_task.service;

import com.muro_akhaladze.gym_task.dto.trainingType.TrainingTypeDto;
import com.muro_akhaladze.gym_task.dto.trainingType.TrainingTypeRequest;
import com.muro_akhaladze.gym_task.entity.TrainingType;
import com.muro_akhaladze.gym_task.exceptions.ApiException;
import com.muro_akhaladze.gym_task.repository.TrainerRepo;
import com.muro_akhaladze.gym_task.repository.TrainingRepo;
import com.muro_akhaladze.gym_task.repository.TrainingTypeRepo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Slf4j
public class TrainingTypeService {
    private final TrainingTypeRepo trainingTypeRepo;
    private final TrainerRepo trainerRepo;
    private final TrainingRepo trainingRepo;

    // Constructor injection
    public TrainingTypeService(TrainingTypeRepo trainingTypeRepo, TrainerRepo trainerRepo, TrainingRepo trainingRepo) {
        this.trainingTypeRepo = trainingTypeRepo;
        this.trainerRepo = trainerRepo;
        this.trainingRepo = trainingRepo;
    }

    /** Creates the training type unless one with that name (case-insensitive) already exists. */
    @Transactional
    public void createIfMissing(String name) {
        if (trainingTypeRepo.findByTrainingTypeNameIgnoreCase(name).isEmpty()) {
            trainingTypeRepo.save(new TrainingType(name));
        }
    }

    @Transactional(readOnly = true)
    public List<TrainingTypeDto> getAll() {
        return trainingTypeRepo.findAll(Sort.by("trainingTypeName")).stream().map(TrainingTypeService::toDto).toList();
    }

    @Transactional(readOnly = true)
    public TrainingTypeDto getById(int id) {
        return toDto(find(id));
    }

    /** @throws ApiException 409 if the name is already taken */
    @Transactional
    public TrainingTypeDto create(TrainingTypeRequest request) {
        String name = request.getName().trim();
        requireUniqueName(name, null);
        TrainingType saved = trainingTypeRepo.save(new TrainingType(name));
        log.info("Created training type {} '{}'", saved.getTrainingTypeId(), name);
        return toDto(saved);
    }

    /** @throws ApiException 404 if missing, 409 if the new name belongs to another type */
    @Transactional
    public TrainingTypeDto update(int id, TrainingTypeRequest request) {
        TrainingType type = find(id);
        String name = request.getName().trim();
        requireUniqueName(name, id);
        type.setTrainingTypeName(name);
        log.info("Renamed training type {} to '{}'", id, name);
        return toDto(type);
    }

    /** @throws ApiException 404 if missing, 409 if a trainer or training still uses it */
    @Transactional
    public void delete(int id) {
        TrainingType type = find(id);
        if (trainerRepo.existsBySpecialization_TrainingTypeId(id) || trainingRepo.existsByTrainingType_TrainingTypeId(id)) {
            throw new ApiException("TRAINING_TYPE_IN_USE",
                    "Training type " + id + " is used by trainers or trainings and cannot be deleted", HttpStatus.CONFLICT);
        }
        trainingTypeRepo.delete(type);
        log.info("Deleted training type {}", id);
    }

    private TrainingType find(int id) {
        return trainingTypeRepo.findById(id)
                .orElseThrow(() -> new ApiException("NOT_FOUND", "Training type " + id + " not found", HttpStatus.NOT_FOUND));
    }

    private void requireUniqueName(String name, Integer ownId) {
        trainingTypeRepo.findByTrainingTypeNameIgnoreCase(name)
                .filter(existing -> ownId == null || existing.getTrainingTypeId() != ownId)
                .ifPresent(existing -> {
                    throw new ApiException("DUPLICATE_TRAINING_TYPE",
                            "Training type '" + name + "' already exists", HttpStatus.CONFLICT);
                });
    }

    private static TrainingTypeDto toDto(TrainingType type) {
        return new TrainingTypeDto(type.getTrainingTypeId(), type.getTrainingTypeName());
    }
}
