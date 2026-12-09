package com.disasterintelligence.core.checkin;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public/check-ins")
public class PublicCheckInController {

    private final PublicCheckInService checkIns;

    public PublicCheckInController(PublicCheckInService checkIns) {
        this.checkIns = checkIns;
    }

    @PostMapping
    public PublicCheckInResponse create(
            @Valid @RequestBody PublicCheckInRequest request
    ) {
        return checkIns.create(request);
    }

    @PostMapping("/lookup")
    public PublicCheckInLookupResponse lookup(
            @Valid @RequestBody PublicCheckInLookupRequest request,
            HttpServletRequest servletRequest
    ) {
        return checkIns.lookup(request, servletRequest.getRemoteAddr());
    }
}
