package com.muro_akhaladze.gym_task.service;

import com.muro_akhaladze.gym_task.dto.training.AddTrainingRequest;
import com.muro_akhaladze.gym_task.dto.training.TraineeTrainingsFilterRequest;
import com.muro_akhaladze.gym_task.dto.training.TrainerTrainingsFilterRequest;
import com.muro_akhaladze.gym_task.dto.training.TrainingResponse;
import com.muro_akhaladze.gym_task.dto.training.UpdateTrainingRequest;
import com.muro_akhaladze.gym_task.entity.Trainee;
import com.muro_akhaladze.gym_task.entity.Trainer;
import com.muro_akhaladze.gym_task.entity.Training;
import com.muro_akhaladze.gym_task.exceptions.ApiException;
import com.muro_akhaladze.gym_task.repository.TrainingRepo;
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
public class TrainingService {

    /** Public sort keys -> entity property paths. Anything else is rejected with 400. */
    private static final Map<String, String> SORT_FIELDS = Map.of(
            "trainingDate", "trainingDate",
            "trainingName", "trainingName",
            "trainingDuration", "trainingDuration",
            "trainingType", "trainingType.trainingTypeName");

    private final TrainingRepo trainingRepo;
    private final TraineeService traineeService;
    private final TrainerService trainerService;
    private final EntityMapper mapper;

    /**
     * Creates a training and makes sure the trainer is linked to the trainee.
     * Only the trainee or the trainer themselves may create it, and both must be active.
     */
    @Transactional
    public TrainingResponse createTraining(AddTrainingRequest request, String callerUsername) {
        if (!request.getTraineeUsername().equals(callerUsername) && !request.getTrainerUsername().equals(callerUsername)) {
            throw new ApiException("FORBIDDEN", HttpStatus.FORBIDDEN, "error.training.participantOnly");
        }
        return createTraining(request);
    }

    /** Creates a training without the caller check (used by the demo data loader). */
    @Transactional
    public TrainingResponse createTraining(AddTrainingRequest request) {
        Trainee trainee = traineeService.getEntity(request.getTraineeUsername());
        Trainer trainer = trainerService.getEntity(request.getTrainerUsername());
        if (!trainee.getUser().isActive() || !trainer.getUser().isActive()) {
            throw new ApiException("INACTIVE_USER", HttpStatus.CONFLICT, "error.training.inactiveUser");
        }

        Training training = new Training();
        training.setTrainee(trainee);
        training.setTrainer(trainer);
        training.setTrainingType(trainer.getSpecialization());
        training.setTrainingName(request.getTrainingName().trim());
        training.setTrainingDate(request.getTrainingDate());
        training.setTrainingDuration(request.getTrainingDuration().longValue());
        Training saved = trainingRepo.save(training);

        if (!trainee.getTrainers().contains(trainer)) {
            trainee.addTrainer(trainer);
        }
        log.info("Created training '{}' for {} with {}", saved.getTrainingName(),
                trainee.getUser().getUsername(), trainer.getUser().getUsername());
        return mapper.toResponse(saved);
    }

    /** All trainings the caller takes part in (as trainee or trainer), paged and sorted. */
    @Transactional(readOnly = true)
    public Page<TrainingResponse> getMyTrainings(String callerUsername, Pageable pageable) {
        log.debug("Listing trainings of {}: page={}, size={}", callerUsername, pageable.getPageNumber(), pageable.getPageSize());
        return trainingRepo.findByParticipant(callerUsername, safePageable(pageable)).map(mapper::toResponse);
    }

    /** Returns one training; only its trainee or trainer may read it. */
    @Transactional(readOnly = true)
    public TrainingResponse getTraining(int id, String callerUsername) {
        log.debug("Reading training {} for {}", id, callerUsername);
        return mapper.toResponse(getOwnTraining(id, callerUsername));
    }

    /** Updates name, date and duration of a training; only its trainee or trainer may do this. */
    @Transactional
    public TrainingResponse updateTraining(int id, UpdateTrainingRequest request, String callerUsername) {
        Training training = getOwnTraining(id, callerUsername);
        training.setTrainingName(request.getTrainingName().trim());
        training.setTrainingDate(request.getTrainingDate());
        training.setTrainingDuration(request.getTrainingDuration().longValue());
        log.info("Updated training {}", id);
        return mapper.toResponse(training);
    }

    /** Deletes a training; only its trainee or trainer may do this. */
    @Transactional
    public void deleteTraining(int id, String callerUsername) {
        trainingRepo.delete(getOwnTraining(id, callerUsername));
        log.info("Deleted training {}", id);
    }

    /** Loads a training (404 if missing) and checks the caller takes part in it (403 otherwise). */
    private Training getOwnTraining(int id, String callerUsername) {
        Training training = trainingRepo.findById(id)
                .orElseThrow(() -> new ApiException("NOT_FOUND", HttpStatus.NOT_FOUND, "error.training.notFound", id));
        boolean isParticipant = training.getTrainee().getUser().getUsername().equals(callerUsername)
                || training.getTrainer().getUser().getUsername().equals(callerUsername);
        if (!isParticipant) {
            throw new ApiException("FORBIDDEN", HttpStatus.FORBIDDEN, "error.training.participantOnly");
        }
        return training;
    }

    @Transactional(readOnly = true)
    public Page<TrainingResponse> getTraineeTrainings(String traineeUsername, TraineeTrainingsFilterRequest filter, Pageable pageable) {
        traineeService.getEntity(traineeUsername); // 404 if missing
        return trainingRepo.findTraineeTrainings(
                        traineeUsername,
                        filter.getFromDate(),
                        filter.getToDate(),
                        blankToNull(filter.getTrainerName()),
                        blankToNull(filter.getTrainingTypeName()),
                        safePageable(pageable))
                .map(mapper::toResponse);
    }

    @Transactional(readOnly = true)
    public Page<TrainingResponse> getTrainerTrainings(String trainerUsername, TrainerTrainingsFilterRequest filter, Pageable pageable) {
        trainerService.getEntity(trainerUsername); // 404 if missing
        return trainingRepo.findTrainerTrainings(
                        trainerUsername,
                        filter.getFromDate(),
                        filter.getToDate(),
                        blankToNull(filter.getTraineeName()),
                        safePageable(pageable))
                .map(mapper::toResponse);
    }

    /**
     * Only allows whitelisted sort keys (so clients cannot sort by e.g. trainee.user.password)
     * and maps them to entity paths. Unknown keys -> 400.
     */
    private Pageable safePageable(Pageable pageable) {
        List<Sort.Order> orders = new ArrayList<>();
        for (Sort.Order order : pageable.getSort()) {
            String property = SORT_FIELDS.get(order.getProperty());
            if (property == null) {
                throw new ApiException("INVALID_SORT", HttpStatus.BAD_REQUEST, "error.sort.invalid", String.join(", ", SORT_FIELDS.keySet()));
            }
            orders.add(new Sort.Order(order.getDirection(), property));
        }
        Sort sort = orders.isEmpty() ? Sort.by(Sort.Direction.DESC, "trainingDate") : Sort.by(orders);
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort.and(Sort.by("id")));
    }

    private static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value;
    }
}
