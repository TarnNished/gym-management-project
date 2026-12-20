package com.muro_akhaladze.gym_task.exceptions;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.muro_akhaladze.gym_task.dto.error.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Centralized exception handling: every exception thrown by a controller or service is turned into
 * an {@link ErrorResponse} JSON body with the matching HTTP status.
 * The Content-Type is always set to application/json, so errors stay JSON even when the client's
 * Accept header asks for something else (e.g. text/html or an image).
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    // ---------- 4xx from our own code ----------

    /** Domain errors thrown by services, e.g. "Training 99 not found" (404), ownership (403), conflicts (409). */
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorResponse> handleApiError(ApiException ex) {
        log.warn("API exception - code: {}, message: {}", ex.getErrorCode(), ex.getMessage());
        return error(ex.getHttpStatus(), ex.getErrorCode(), ex.getMessage());
    }

    // ---------- 400: validation ----------

    /** A {@code @Valid @RequestBody} / {@code @Valid @ModelAttribute} object failed validation. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleFieldValidation(MethodArgumentNotValidException ex) {
        Map<String, String> violations = new LinkedHashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            String message = fieldError.isBindingFailure()
                    ? "Invalid value '" + fieldError.getRejectedValue() + "'" + expectedFormatHint(fieldError)
                    : fieldError.getDefaultMessage();
            violations.putIfAbsent(fieldError.getField(), message);
        }
        ex.getBindingResult().getGlobalErrors().forEach(global ->
                violations.putIfAbsent(global.getObjectName(), global.getDefaultMessage()));
        log.warn("Validation error: {}", violations);
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_FAILURE", "Input validation failed", violations);
    }

    /** Constraints on method parameters (e.g. {@code @Min} on a {@code @PathVariable}). */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ErrorResponse> handleMethodValidation(HandlerMethodValidationException ex) {
        Map<String, String> violations = new LinkedHashMap<>();
        ex.getParameterValidationResults().forEach(result -> {
            String name = result.getMethodParameter().getParameterName();
            result.getResolvableErrors().forEach(err -> violations.putIfAbsent(name, err.getDefaultMessage()));
        });
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_FAILURE", "Input validation failed", violations);
    }

    /** Bean Validation on a {@code @Validated} service or controller. */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraintViolation(ConstraintViolationException ex) {
        Map<String, String> violations = ex.getConstraintViolations().stream()
                .collect(Collectors.toMap(v -> v.getPropertyPath().toString(), v -> v.getMessage(),
                        (a, b) -> a, LinkedHashMap::new));
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_FAILURE", "Input validation failed", violations);
    }

    // ---------- 400: malformed requests ----------

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadableRequest(HttpMessageNotReadableException ex) {
        log.warn("Malformed request body: {}", ex.getMessage());
        if (ex.getCause() instanceof MismatchedInputException mismatch && !mismatch.getPath().isEmpty()) {
            String field = mismatch.getPath().stream()
                    .map(ref -> ref.getFieldName() != null ? ref.getFieldName() : "[" + ref.getIndex() + "]")
                    .collect(Collectors.joining("."));
            String expected = mismatch.getTargetType() != null ? mismatch.getTargetType().getSimpleName() : "another type";
            // same code and shape as a bad value in a query parameter (binding failure below)
            return error(HttpStatus.BAD_REQUEST, "VALIDATION_FAILURE", "Input validation failed",
                    Map.of(field, "Invalid value (expected " + expected + (expected.equals("LocalDate") ? ", yyyy-MM-dd" : "") + ")"));
        }
        if (ex.getCause() instanceof JsonMappingException) {
            return error(HttpStatus.BAD_REQUEST, "INVALID_JSON", "Request body does not match the expected JSON structure");
        }
        return error(HttpStatus.BAD_REQUEST, "INVALID_JSON", "Request body is missing or is not valid JSON");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return error(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER",
                "Parameter '" + ex.getName() + "' has an invalid value '" + ex.getValue() + "'");
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParameter(MissingServletRequestParameterException ex) {
        return error(HttpStatus.BAD_REQUEST, "MISSING_PARAMETER",
                "Required query parameter '" + ex.getParameterName() + "' is missing");
    }

    @ExceptionHandler(PropertyReferenceException.class)
    public ResponseEntity<ErrorResponse> handleBadSort(PropertyReferenceException ex) {
        return error(HttpStatus.BAD_REQUEST, "INVALID_SORT", "Unknown sort property: " + ex.getPropertyName());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(IllegalArgumentException ex) {
        log.warn("Bad request: {}", ex.getMessage());
        return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Invalid request");
    }

    // ---------- 401 / 403 thrown inside controllers ----------

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ErrorResponse> handleAuthentication(AuthenticationException ex) {
        return error(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Authentication required");
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex) {
        return error(HttpStatus.FORBIDDEN, "FORBIDDEN", "Access denied");
    }

    // ---------- other 4xx ----------

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleResourceNotFound(NoResourceFoundException ex) {
        return error(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "No endpoint " + ex.getHttpMethod() + " /" + ex.getResourcePath());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleUnsupportedMethod(HttpRequestMethodNotSupportedException ex) {
        return error(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_SUPPORTED",
                "HTTP method " + ex.getMethod() + " is not allowed for this endpoint");
    }

    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<ErrorResponse> handleNotAcceptable(HttpMediaTypeNotAcceptableException ex) {
        return error(HttpStatus.NOT_ACCEPTABLE, "NOT_ACCEPTABLE", "This API only produces application/json");
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMediaType(HttpMediaTypeNotSupportedException ex) {
        return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE",
                "Content-Type '" + ex.getContentType() + "' is not supported; send application/json");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleConflict(DataIntegrityViolationException ex) {
        log.warn("Data integrity violation: {}", ex.getMostSpecificCause().getMessage());
        return error(HttpStatus.CONFLICT, "CONFLICT", "The request conflicts with existing data");
    }

    // ---------- 500 ----------

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleAllOtherExceptions(Exception ex) {
        log.error("Unexpected error: ", ex);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "SERVER_ERROR", "Something went wrong. Please contact support.");
    }

    // ---------- helpers ----------

    private static ResponseEntity<ErrorResponse> error(HttpStatus status, String code, String message) {
        return error(status, code, message, null);
    }

    private static ResponseEntity<ErrorResponse> error(HttpStatus status, String code, String message,
                                                       Map<String, String> fieldErrors) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new ErrorResponse(status.value(), code, message, currentPath(), fieldErrors));
    }

    private static String currentPath() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest request = attrs.getRequest();
            return request.getRequestURI();
        }
        return null;
    }

    private static String expectedFormatHint(FieldError fieldError) {
        String text = String.valueOf(fieldError.getCodes() == null ? "" : String.join(",", fieldError.getCodes()));
        if (text.contains("LocalDate")) return " (expected yyyy-MM-dd)";
        if (text.contains("Integer") || text.contains("Long") || text.contains("int")) return " (expected a number)";
        if (text.contains("Boolean")) return " (expected true or false)";
        return "";
    }
}
