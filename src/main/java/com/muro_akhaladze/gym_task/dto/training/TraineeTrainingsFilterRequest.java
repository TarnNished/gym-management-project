package com.muro_akhaladze.gym_task.dto.training;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/** Optional query-string filters for GET /trainees/{username}/trainings (bound with @ModelAttribute). */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class TraineeTrainingsFilterRequest {
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate fromDate;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate toDate;

    @Size(max = 50, message = "{validation.trainerName.size}")
    @Pattern(regexp = "[^\\p{Cc}\\p{Zl}\\p{Zp}]*", message = "{validation.noControlChars}")
    private String trainerName;

    @Size(max = 50, message = "{validation.name.size}")
    @Pattern(regexp = "[^\\p{Cc}\\p{Zl}\\p{Zp}]*", message = "{validation.noControlChars}")
    private String trainingTypeName;

    @AssertTrue(message = "{validation.dateRange}")
    public boolean isDateRangeValid() {
        return fromDate == null || toDate == null || !fromDate.isAfter(toDate);
    }
}
