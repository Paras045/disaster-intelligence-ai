package com.disasterintelligence.core.sos;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({"/sos", "/api/sos"})
public class SosReportController {

    private final SosSubmissionService submissions;

    public SosReportController(SosSubmissionService submissions) {
        this.submissions = submissions;
    }

    @PostMapping
    public ResponseEntity<SosAcceptedResponse> submit(
            @Valid @RequestBody SosReportRequest request,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest servletRequest
    ) {
        SosAcceptedResponse response = submissions.submit(
                request,
                jwt,
                servletRequest.getRemoteAddr()
        );
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }
}
