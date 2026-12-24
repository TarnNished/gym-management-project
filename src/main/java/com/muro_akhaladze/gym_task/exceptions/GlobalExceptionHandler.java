package com.muro_akhaladze.gym_task.exceptions;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.muro_akhaladze.gym_task.dto.error.ErrorResponse;
import com.muro_akhaladze.gym_task.i18n.Messages;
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

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Centralized exception handling: every exception thrown by a controller or service becomes an
 * {@link ErrorResponse} JSON body with the matching HTTP status.
 * <ul>
 *   <li>Messages are localized: keys are looked up in messages*.properties in the request's language
 *       (Georgian by default, English with Accept-Language: en or ?lang=en).</li>
 *   <li>The Content-Type is always application/json, whatever the client's Accept header.</li>
 *   <li>Logging: 4xx at INFO with code, status and path (no request bodies, values or secrets);
 *       5xx at ERROR with the stack trace (also written to the separate error log).</li>
 * </ul>
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    private final Messages messages;

    // Constructor injection
    public GlobalExceptionHandler(Messages messages) {
        this.messages = messages;
    }

    // ---------- 4xx from our own code ----------

    /** Domain errors thrown by services, e.g. "Training 99 not found" (404), ownership (403), conflicts (409). */
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorResponse> handleApiError(ApiException ex) {
        String message = messages.get(ex.getMessageKey(), ex.getArgs());
        if (ex.getHttpStatus().is5xxServerError()) {
            // a real failure on our side: ERROR with the stack trace of the original cause
            log.error("Server error {} {} on {} {} key={}", ex.getHttpStatus().value(), ex.getErrorCode(),
                    currentMethod(), currentPath(), ex.getMessageKey(), ex);
            return response(ex.getHttpStatus(), ex.getErrorCode(), message, null);
        }
        return error(ex.getHttpStatus(), ex.getErrorCode(), message, null, "key=" + ex.getMessageKey());
    }

    // ---------- 400: validation ----------

    /** A {@code @Valid @RequestBody} / {@code @Valid @ModelAttribute} object failed validation. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleFieldValidation(MethodArgumentNotValidException ex) {
        Map<String, String> violations = new LinkedHashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            // already localized by the validator; binding failures (e.g. "abc" for a date) are worded here
            String message = fieldError.isBindingFailure()
                    ? invalidValue(fieldError.getRejectedValue(), hintKey(fieldError))
                    : fieldError.getDefaultMessage();
            // class-level checks like isDateRangeValid() are reported on the field the client can fix
            String field = "dateRangeValid".equals(fieldError.getField()) ? "toDate" : fieldError.getField();
            violations.putIfAbsent(field, message);
        }
        ex.getBindingResult().getGlobalErrors().forEach(global ->
                violations.putIfAbsent(global.getObjectName(), global.getDefaultMessage()));
        return validationError(violations);
    }

    /** Constraints on method parameters (e.g. {@code @Min} on a {@code @PathVariable}). */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ErrorResponse> handleMethodValidation(HandlerMethodValidationException ex) {
        Map<String, String> violations = new LinkedHashMap<>();
        ex.getParameterValidationResults().forEach(result -> {
            String name = result.getMethodParameter().getParameterName();
            result.getResolvableErrors().forEach(err -> violations.putIfAbsent(name, err.getDefaultMessage()));
        });
        return validationError(violations);
    }

    /** Bean Validation on a {@code @Validated} service or controller. */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraintViolation(ConstraintViolationException ex) {
        Map<String, String> violations = ex.getConstraintViolations().stream()
                .collect(Collectors.toMap(v -> v.getPropertyPath().toString(), v -> v.getMessage(),
                        (a, b) -> a, LinkedHashMap::new));
        return validationError(violations);
    }

    // ---------- 400: malformed requests ----------

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadableRequest(HttpMessageNotReadableException ex) {
        if (ex.getCause() instanceof MismatchedInputException mismatch && !mismatch.getPath().isEmpty()) {
            String field = mismatch.getPath().stream()
                    .map(ref -> ref.getFieldName() != null ? ref.getFieldName() : "[" + ref.getIndex() + "]")
                    .collect(Collectors.joining("."));
            // same code and shape as a bad value in a query parameter
            String text = mismatch instanceof com.fasterxml.jackson.databind.exc.InvalidFormatException invalid && invalid.getValue() != null
                    ? messages.get("validation.invalidValueHint", invalid.getValue(), hint(mismatch.getTargetType()))
                    : messages.get("validation.wrongType", hint(mismatch.getTargetType()));
            return validationError(Map.of(field, text));
        }
        // the exception text can quote the request body (which may contain a password): log only its type
        String key = ex.getCause() instanceof JsonMappingException ? "error.json.structure" : "error.json.malformed";
        return error(HttpStatus.BAD_REQUEST, "INVALID_JSON", messages.get(key), null,
                "cause=" + (ex.getCause() == null ? "none" : ex.getCause().getClass().getSimpleName()));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return error(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER",
                messages.get("error.parameter.invalid", ex.getName(), ex.getValue()), null, "parameter=" + ex.getName());
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParameter(MissingServletRequestParameterException ex) {
        return error(HttpStatus.BAD_REQUEST, "MISSING_PARAMETER",
                messages.get("error.parameter.missing", ex.getParameterName()), null, "parameter=" + ex.getParameterName());
    }

    @ExceptionHandler(PropertyReferenceException.class)
    public ResponseEntity<ErrorResponse> handleBadSort(PropertyReferenceException ex) {
        return error(HttpStatus.BAD_REQUEST, "INVALID_SORT",
                messages.get("error.sort.unknown", ex.getPropertyName()), null, "sort=" + ex.getPropertyName());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(IllegalArgumentException ex) {
        return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST", messages.get("error.badRequest"), null,
                "exception=IllegalArgumentException");
    }

    // ---------- 401 / 403 thrown inside controllers ----------

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ErrorResponse> handleAuthentication(AuthenticationException ex) {
        return error(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", messages.get("error.unauthorized"), null, "");
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex) {
        return error(HttpStatus.FORBIDDEN, "FORBIDDEN", messages.get("error.forbidden"), null, "");
    }

    // ---------- other 4xx ----------

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleResourceNotFound(NoResourceFoundException ex) {
        return error(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND",
                messages.get("error.endpoint.notFound", ex.getHttpMethod(), ex.getResourcePath()), null, "");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleUnsupportedMethod(HttpRequestMethodNotSupportedException ex) {
        return error(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_SUPPORTED",
                messages.get("error.method.notAllowed", ex.getMethod()), null, "");
    }

    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<ErrorResponse> handleNotAcceptable(HttpMediaTypeNotAcceptableException ex) {
        return error(HttpStatus.NOT_ACCEPTABLE, "NOT_ACCEPTABLE", messages.get("error.notAcceptable"), null, "");
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMediaType(HttpMediaTypeNotSupportedException ex) {
        return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE",
                messages.get("error.mediaType.unsupported", String.valueOf(ex.getContentType())), null, "");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleConflict(DataIntegrityViolationException ex) {
        return error(HttpStatus.CONFLICT, "CONFLICT", messages.get("error.conflict"), null,
                "cause=" + ex.getMostSpecificCause().getClass().getSimpleName());
    }

    /** e.g. a page number so large that the offset overflows: a bad request, not a server error. */
    @ExceptionHandler(org.springframework.dao.InvalidDataAccessApiUsageException.class)
    public ResponseEntity<ErrorResponse> handleBadDataAccessUsage(org.springframework.dao.InvalidDataAccessApiUsageException ex) {
        return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST", messages.get("error.page.tooLarge"), null,
                "exception=InvalidDataAccessApiUsageException");
    }

    // ---------- 500 ----------

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleAllOtherExceptions(Exception ex) {
        log.error("Unexpected error on {} {}", currentMethod(), currentPath(), ex);
        return response(HttpStatus.INTERNAL_SERVER_ERROR, "SERVER_ERROR", messages.get("error.server"), null);
    }

    // ---------- helpers ----------

    private ResponseEntity<ErrorResponse> validationError(Map<String, String> violations) {
        // field names only: rejected values are never logged
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_FAILURE", messages.get("error.validation"), violations,
                "fields=" + violations.keySet());
    }

    /**
     * Builds the response and logs the 4xx with safe details (code, status, path, key/field names).
     * Client mistakes are expected traffic: INFO in the main log. WARN and ERROR (the separate error log)
     * are kept for security warnings (SECURITY_AUDIT) and real server errors.
     */
    private ResponseEntity<ErrorResponse> error(HttpStatus status, String code, String message,
                                                Map<String, String> fieldErrors, String safeDetails) {
        log.info("Client error {} {} on {} {} {}", status.value(), code, currentMethod(), currentPath(), safeDetails);
        return response(status, code, message, fieldErrors);
    }

    private static ResponseEntity<ErrorResponse> response(HttpStatus status, String code, String message,
                                                          Map<String, String> fieldErrors) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new ErrorResponse(status.value(), code, message, currentPath(), fieldErrors));
    }

    private String invalidValue(Object rejected, String hintKey) {
        return hintKey == null
                ? messages.get("validation.invalidValue", rejected)
                : messages.get("validation.invalidValueHint", rejected, messages.get(hintKey));
    }

    private String hint(Class<?> type) {
        String key = hintKey(type);
        return key != null ? messages.get(key) : messages.get("validation.expected.type", type == null ? "?" : type.getSimpleName());
    }

    private static String hintKey(FieldError fieldError) {
        String codes = fieldError.getCodes() == null ? "" : String.join(",", fieldError.getCodes());
        if (codes.contains("LocalDate")) return "validation.expected.date";
        if (codes.contains("Integer") || codes.contains("Long") || codes.contains("int")) return "validation.expected.number";
        if (codes.contains("Boolean")) return "validation.expected.boolean";
        return null;
    }

    private static String hintKey(Class<?> type) {
        if (type == null) return null;
        if (type == LocalDate.class) return "validation.expected.date";
        if (Number.class.isAssignableFrom(type) || type == int.class || type == long.class) return "validation.expected.number";
        if (type == Boolean.class || type == boolean.class) return "validation.expected.boolean";
        if (type == String.class) return "validation.expected.text";
        if (java.util.Collection.class.isAssignableFrom(type)) return "validation.expected.list";
        return null;
    }

    private static HttpServletRequest currentRequest() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs ? attrs.getRequest() : null;
    }

    private static String currentPath() {
        HttpServletRequest request = currentRequest();
        return request == null ? null : request.getRequestURI();
    }

    private static String currentMethod() {
        HttpServletRequest request = currentRequest();
        return request == null ? "" : request.getMethod();
    }
}
