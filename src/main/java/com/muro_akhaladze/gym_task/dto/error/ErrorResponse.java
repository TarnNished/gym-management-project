package com.muro_akhaladze.gym_task.dto.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * The one JSON shape every error uses: controllers (GlobalExceptionHandler), Spring Security
 * (401/403 in SecurityConfig) and anything that reaches /error (JsonErrorController).
 */
@Data
@NoArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonPropertyOrder({"timestamp", "status", "error", "message", "path", "fieldErrors"})
@Schema(description = "Error returned for every failed request")
public class ErrorResponse {
    @Schema(example = "2026-12-20T22:45:50.060+04:00")
    private OffsetDateTime timestamp = OffsetDateTime.now();

    @Schema(description = "HTTP status code", example = "404")
    private Integer status;

    @Schema(description = "Machine-readable error code", example = "NOT_FOUND")
    private String error;

    @Schema(description = "Human-readable message", example = "Training 99 not found")
    private String message;

    @Schema(description = "Request path", example = "/api/v1/trainings/99")
    private String path;

    @Schema(description = "Validation errors per field (only for validation failures)")
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private Map<String, String> fieldErrors;

    public ErrorResponse(int status, String error, String message, String path, Map<String, String> fieldErrors) {
        this.status = status;
        this.error = error;
        this.message = message;
        this.path = path;
        this.fieldErrors = fieldErrors;
    }
}
