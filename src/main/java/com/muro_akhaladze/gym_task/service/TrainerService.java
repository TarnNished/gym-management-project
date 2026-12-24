package com.muro_akhaladze.gym_task.service;

import com.muro_akhaladze.gym_task.dto.auth.RegistrationResponse;
import com.muro_akhaladze.gym_task.dto.trainer.TrainerProfileResponse;
import com.muro_akhaladze.gym_task.dto.trainer.TrainerRegistrationRequest;
import com.muro_akhaladze.gym_task.dto.trainer.TrainerShortInfo;
import com.muro_akhaladze.gym_task.dto.trainer.TrainerUpdateRequest;
import com.muro_akhaladze.gym_task.entity.Trainer;
import com.muro_akhaladze.gym_task.entity.TrainingType;
import com.muro_akhaladze.gym_task.entity.User;
import com.muro_akhaladze.gym_task.exceptions.ApiException;
import com.muro_akhaladze.gym_task.logging.SecurityAudit;
import com.muro_akhaladze.gym_task.repository.TrainerRepo;
import com.muro_akhaladze.gym_task.repository.TrainingRepo;
import com.muro_akhaladze.gym_task.repository.TrainingTypeRepo;
import com.muro_akhaladze.gym_task.repository.UserRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor // generates the constructor used for constructor injection
public class TrainerService {

    /** Public sort keys -> entity property paths. Anything else is rejected with 400. */
    private static final Map<String, String> SORT_FIELDS = Map.of(
            "firstName", "user.firstName",
            "lastName", "user.lastName",
            "username", "user.userName",
            "specialization", "specialization.trainingTypeName");

    private static final int MAX_PAGE_SIZE = 100;

    private final TrainerRepo trainerRepo;
    private final TrainingTypeRepo trainingTypeRepo;
    private final TrainingRepo trainingRepo;
    private final FileStorageService fileStorageService;
    private final UserRepo userRepo;
    private final UserService userService;
    private final EntityMapper mapper;

    @Transactional
    public RegistrationResponse register(TrainerRegistrationRequest request) {
        String rawPassword = userService.generatePassword();
        RegistrationResponse response = register(request, rawPassword);
        response.setPassword(rawPassword);
        return response;
    }

    /** Registration with a known password (used by the demo data loader). */
    @Transactional
    public RegistrationResponse register(TrainerRegistrationRequest request, String rawPassword) {
        TrainingType specialization = findTrainingType(request.getSpecialization());
        User user = userRepo.save(userService.newUser(request.getFirstName(), request.getLastName(), rawPassword));
        trainerRepo.save(new Trainer(user, specialization));
        log.info("Registered trainer {}", user.getUsername());
        SecurityAudit.info("USER_REGISTERED", "user={} role=TRAINER", user.getUsername());
        return new RegistrationResponse(user.getUsername(), null);
    }

    @Transactional(readOnly = true)
    public TrainerProfileResponse getProfile(String username) {
        log.debug("Reading trainer profile {}", username);
        return mapper.toProfile(getEntity(username));
    }

    @Transactional
    public TrainerProfileResponse update(String username, TrainerUpdateRequest request) {
        Trainer trainer = getEntity(username);
        User user = trainer.getUser();
        user.setFirstName(request.getFirstName());
        user.setLastName(request.getLastName());
        user.setActive(request.getIsActive());
        trainer.setSpecialization(findTrainingType(request.getSpecialization()));
        log.info("Updated trainer {}", username);
        return mapper.toProfile(trainer);
    }

    /** Deletes the trainer, its trainings, its trainee links, its user row and its photo file. */
    @Transactional
    public void delete(String username) {
        Trainer trainer = getEntity(username);
        String photo = trainer.getUser().getPhotoPath();
        trainingRepo.deleteAllByTrainer(trainer);
        trainer.detachFromTrainees();
        trainerRepo.delete(trainer); // CascadeType.REMOVE also deletes the User
        if (photo != null) {
            fileStorageService.delete(photo);
        }
        log.info("Deleted trainer {}", username);
        SecurityAudit.info("USER_DELETED", "user={} role=TRAINER", username);
    }

    /**
     * Server-side pagination + sorting of active trainers, optionally filtered by specialization.
     * The client's {@link Pageable} (page, size, sort=field,dir) is checked: sort keys must be one of
     * firstName, lastName, username, specialization (mapped to entity paths); anything else -> 400.
     */
    @Transactional(readOnly = true)
    public Page<TrainerShortInfo> listTrainers(String specialization, Pageable requested) {
        log.debug("Listing trainers: specialization={}, page={}, size={}", specialization, requested.getPageNumber(), requested.getPageSize());
        List<Sort.Order> orders = new ArrayList<>();
        for (Sort.Order order : requested.getSort()) {
            String property = SORT_FIELDS.get(order.getProperty());
            if (property == null) {
                throw new ApiException("INVALID_SORT", HttpStatus.BAD_REQUEST, "error.sort.invalid", String.join(", ", SORT_FIELDS.keySet()));
            }
            orders.add(new Sort.Order(order.getDirection(), property));
        }
        Sort sort = (orders.isEmpty() ? Sort.by("user.lastName") : Sort.by(orders)).and(Sort.by("id"));
        Pageable pageable = PageRequest.of(requested.getPageNumber(),
                Math.min(requested.getPageSize(), MAX_PAGE_SIZE), sort);

        Page<Trainer> trainers = (specialization == null || specialization.isBlank())
                ? trainerRepo.findByUserIsActiveTrue(pageable)
                : trainerRepo.findBySpecializationTrainingTypeNameIgnoreCaseAndUserIsActiveTrue(specialization, pageable);

        return trainers.map(mapper::toShortInfo);
    }

    Trainer getEntity(String username) {
        return trainerRepo.findByUserUserName(username)
                .orElseThrow(() -> new ApiException("NOT_FOUND", HttpStatus.NOT_FOUND, "error.trainer.notFound", username));
    }

    private TrainingType findTrainingType(String name) {
        return trainingTypeRepo.findByTrainingTypeNameIgnoreCase(name.trim())
                .orElseThrow(() -> new ApiException("NOT_FOUND", HttpStatus.NOT_FOUND, "error.specialization.notFound", name));
    }
}
