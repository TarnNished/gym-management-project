package com.muro_akhaladze.gym_task.exceptions;

import com.muro_akhaladze.gym_task.dto.error.ErrorResponse;
import com.muro_akhaladze.gym_task.i18n.Messages;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.web.servlet.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Replaces Spring Boot's whitelabel /error page. Errors that happen outside a controller
 * (in a servlet filter, or for URLs no controller handles) also come back as {@link ErrorResponse} JSON.
 */
@Hidden
@RestController
public class JsonErrorController implements ErrorController {

    private final Messages messages;

    // Constructor injection
    public JsonErrorController(Messages messages) {
        this.messages = messages;
    }

    @RequestMapping("/error")
    public ResponseEntity<ErrorResponse> error(HttpServletRequest request) {
        Object code = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        // no error attributes = someone opened /error directly: there is nothing here
        HttpStatus status = code instanceof Integer c && HttpStatus.resolve(c) != null
                ? HttpStatus.valueOf(c) : HttpStatus.NOT_FOUND;
        Object uri = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        String path = uri != null ? uri.toString() : request.getRequestURI();
        String message = status.is5xxServerError() ? messages.get("error.server")
                : status == HttpStatus.NOT_FOUND ? messages.get("error.resource.notFound")
                : messages.get("error.http.generic", status.value());
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new ErrorResponse(status.value(), status.name(), message, path, null));
    }
}
