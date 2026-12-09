package com.disasterintelligence.core.web;

import com.disasterintelligence.core.auth.EmailAlreadyRegisteredException;
import com.disasterintelligence.core.auth.InvalidCredentialsException;
import com.disasterintelligence.core.auth.InvalidPasswordException;
import com.disasterintelligence.core.auth.InvalidRefreshTokenException;
import com.disasterintelligence.core.auth.RegistrationDisabledException;
import com.disasterintelligence.core.analytics.AnalyticsServiceUnavailableException;
import com.disasterintelligence.core.shelter.InsufficientBedsException;
import com.disasterintelligence.core.shelter.ShelterNotFoundException;
import com.disasterintelligence.core.sos.IllegalSosStatusTransitionException;
import com.disasterintelligence.core.sos.InvalidRescueTeamException;
import com.disasterintelligence.core.sos.SosIncidentNotFoundException;
import com.disasterintelligence.core.sos.SosFalseAlarmReasonRequiredException;
import com.disasterintelligence.core.sos.SosQueueUnavailableException;
import com.disasterintelligence.core.sos.SosRateLimitExceededException;
import com.disasterintelligence.core.sos.SosSubmissionAuthenticationException;
import com.disasterintelligence.core.sos.SosUrgencyChangeException;
import com.disasterintelligence.core.admin.InvalidStaffRoleException;
import com.disasterintelligence.core.checkin.CheckInNotFoundException;
import com.disasterintelligence.core.checkin.CheckInRateLimitExceededException;
import jakarta.validation.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpHeaders;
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

    @ExceptionHandler(RegistrationDisabledException.class)
    public ResponseEntity<ApiError> handleRegistrationDisabled(WebRequest request) {
        return response(
                HttpStatus.FORBIDDEN,
                "REGISTRATION_DISABLED",
                "Public registration is disabled; staff accounts are created by a command administrator",
                request,
                Map.of()
        );
    }

    @ExceptionHandler(InvalidStaffRoleException.class)
    public ResponseEntity<ApiError> handleInvalidStaffRole(WebRequest request) {
        return response(
                HttpStatus.BAD_REQUEST,
                "INVALID_STAFF_ROLE",
                "Only staff roles may be created",
                request,
                Map.of("role", "CITIZEN is not a staff role")
        );
    }

    @ExceptionHandler(CheckInNotFoundException.class)
    public ResponseEntity<ApiError> handleCheckInNotFound(WebRequest request) {
        return response(
                HttpStatus.NOT_FOUND,
                "CHECK_IN_NOT_FOUND",
                "No matching check-in was found",
                request,
                Map.of()
        );
    }

    @ExceptionHandler(CheckInRateLimitExceededException.class)
    public ResponseEntity<ApiError> handleCheckInRateLimit(
            CheckInRateLimitExceededException exception,
            WebRequest request
    ) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(
                        HttpHeaders.RETRY_AFTER,
                        Long.toString(exception.retryAfterSeconds())
                )
                .body(ApiError.of(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "CHECK_IN_LOOKUP_RATE_LIMITED",
                        "Check-in lookup rate limit exceeded",
                        ((ServletWebRequest) request).getRequest().getRequestURI(),
                        Map.of()
                ));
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

    @ExceptionHandler(SosRateLimitExceededException.class)
    public ResponseEntity<ApiError> handleSosRateLimit(
            SosRateLimitExceededException exception,
            WebRequest request
    ) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(exception.retryAfterSeconds()))
                .body(ApiError.of(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "SOS_RATE_LIMITED",
                        "SOS report rate limit exceeded",
                        ((ServletWebRequest) request).getRequest().getRequestURI(),
                        Map.of()
                ));
    }

    @ExceptionHandler(SosQueueUnavailableException.class)
    public ResponseEntity<ApiError> handleSosQueueUnavailable(WebRequest request) {
        return response(
                HttpStatus.SERVICE_UNAVAILABLE,
                "SOS_QUEUE_UNAVAILABLE",
                "SOS reports cannot be queued right now",
                request,
                Map.of()
        );
    }

    @ExceptionHandler(AnalyticsServiceUnavailableException.class)
    public ResponseEntity<ApiError> handleAnalyticsUnavailable(WebRequest request) {
        return response(
                HttpStatus.SERVICE_UNAVAILABLE,
                "ANALYTICS_UNAVAILABLE",
                "Analytics service is temporarily unavailable; retry shortly",
                request,
                Map.of()
        );
    }

    @ExceptionHandler(SosIncidentNotFoundException.class)
    public ResponseEntity<ApiError> handleSosIncidentNotFound(WebRequest request) {
        return response(
                HttpStatus.NOT_FOUND,
                "SOS_INCIDENT_NOT_FOUND",
                "The requested SOS incident was not found",
                request,
                Map.of()
        );
    }

    @ExceptionHandler(IllegalSosStatusTransitionException.class)
    public ResponseEntity<ApiError> handleIllegalSosStatusTransition(WebRequest request) {
        return response(
                HttpStatus.CONFLICT,
                "ILLEGAL_STATUS_TRANSITION",
                "The requested SOS incident status transition is not allowed",
                request,
                Map.of()
        );
    }

    @ExceptionHandler(InvalidRescueTeamException.class)
    public ResponseEntity<ApiError> handleInvalidRescueTeam(WebRequest request) {
        return response(
                HttpStatus.BAD_REQUEST,
                "INVALID_RESCUE_TEAM",
                "The assigned user is not an active rescue team member",
                request,
                Map.of()
        );
    }

    @ExceptionHandler(SosFalseAlarmReasonRequiredException.class)
    public ResponseEntity<ApiError> handleFalseAlarmReasonRequired(WebRequest request) {
        return response(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_ERROR",
                "A reason note is required for a false-alarm transition",
                request,
                Map.of("note", "A reason note is required")
        );
    }

    @ExceptionHandler(SosUrgencyChangeException.class)
    public ResponseEntity<ApiError> handleSosUrgencyChange(WebRequest request) {
        return response(
                HttpStatus.CONFLICT,
                "INVALID_URGENCY_CHANGE",
                "The requested SOS incident urgency change is not allowed",
                request,
                Map.of()
        );
    }

    @ExceptionHandler({
            InvalidCredentialsException.class,
            InvalidRefreshTokenException.class,
            SosSubmissionAuthenticationException.class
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
