package com.disasterintelligence.core.web;

import com.disasterintelligence.core.auth.EmailAlreadyRegisteredException;
import com.disasterintelligence.core.auth.InvalidCredentialsException;
import com.disasterintelligence.core.auth.InvalidPasswordException;
import com.disasterintelligence.core.auth.InvalidRefreshTokenException;
import com.disasterintelligence.core.shelter.InsufficientBedsException;
import com.disasterintelligence.core.shelter.ShelterNotFoundException;
import jakarta.validation.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(
            MethodArgumentNotValidException exception,
            WebRequest request
    ) {
        Map<String, String> details = new LinkedHashMap<>();
        for (FieldError error : exception.getBindingResult().getFieldErrors()) {
            details.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        return response(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_ERROR",
                "Request validation failed",
                request,
                details
        );
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadableRequest(WebRequest request) {
        return response(
                HttpStatus.BAD_REQUEST,
                "INVALID_REQUEST",
                "Request body is invalid",
                request,
                Map.of()
        );
    }

    @ExceptionHandler(EmailAlreadyRegisteredException.class)
    public ResponseEntity<ApiError> handleDuplicateEmail(WebRequest request) {
        return response(
                HttpStatus.CONFLICT,
                "EMAIL_ALREADY_REGISTERED",
                "An account with this email already exists",
                request,
                Map.of()
        );
    }

    @ExceptionHandler(InvalidPasswordException.class)
    public ResponseEntity<ApiError> handleInvalidPassword(WebRequest request) {
        return response(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_ERROR",
                "Password must not exceed 72 UTF-8 bytes",
                request,
                Map.of("password", "Password must not exceed 72 UTF-8 bytes")
        );
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> handleDataConflict(WebRequest request) {
        return response(
                HttpStatus.CONFLICT,
                "DATA_CONFLICT",
                "The request conflicts with existing data",
                request,
                Map.of()
        );
    }

    @ExceptionHandler(InsufficientBedsException.class)
    public ResponseEntity<ApiError> handleInsufficientBeds(WebRequest request) {
        return response(
                HttpStatus.CONFLICT,
                "INSUFFICIENT_BEDS",
                "The shelter does not have enough available beds",
                request,
                Map.of()
        );
    }

    @ExceptionHandler(ShelterNotFoundException.class)
    public ResponseEntity<ApiError> handleShelterNotFound(WebRequest request) {
        return response(
                HttpStatus.NOT_FOUND,
                "SHELTER_NOT_FOUND",
                "The requested shelter was not found",
                request,
                Map.of()
        );
    }

    @ExceptionHandler({
            HandlerMethodValidationException.class,
            ConstraintViolationException.class
    })
    public ResponseEntity<ApiError> handleMethodValidation(WebRequest request) {
        return response(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_ERROR",
                "Request validation failed",
                request,
                Map.of()
        );
    }

    @ExceptionHandler({
            InvalidCredentialsException.class,
            InvalidRefreshTokenException.class
    })
    public ResponseEntity<ApiError> handleAuthenticationFailure(WebRequest request) {
        return response(
                HttpStatus.UNAUTHORIZED,
                "AUTHENTICATION_FAILED",
                "Authentication failed",
                request,
                Map.of()
        );
    }

    private ResponseEntity<ApiError> response(
            HttpStatus status,
            String code,
            String message,
            WebRequest request,
            Map<String, String> details
    ) {
        String path = ((ServletWebRequest) request).getRequest().getRequestURI();
        return ResponseEntity.status(status)
                .body(ApiError.of(status, code, message, path, details));
    }
}
