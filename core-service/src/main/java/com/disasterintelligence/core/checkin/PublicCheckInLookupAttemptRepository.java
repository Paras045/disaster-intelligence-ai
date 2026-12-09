package com.disasterintelligence.core.checkin;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface PublicCheckInLookupAttemptRepository
        extends JpaRepository<PublicCheckInLookupAttempt, UUID> {
}
