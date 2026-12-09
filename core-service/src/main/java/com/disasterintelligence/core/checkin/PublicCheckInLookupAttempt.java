package com.disasterintelligence.core.checkin;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "public_checkin_lookup_attempts")
public class PublicCheckInLookupAttempt {

    @Id
    private UUID id;

    @Column(name = "phone_hash", nullable = false, length = 64)
    private String phoneHash;

    @Column(name = "ip_hash", nullable = false, length = 64)
    private String ipHash;

    @Column(nullable = false)
    private boolean succeeded;

    @Column(name = "attempted_at", nullable = false)
    private Instant attemptedAt;

    protected PublicCheckInLookupAttempt() {
    }

    public PublicCheckInLookupAttempt(
            String phoneHash,
            String ipHash,
            boolean succeeded,
            Instant attemptedAt
    ) {
        this.id = UUID.randomUUID();
        this.phoneHash = phoneHash;
        this.ipHash = ipHash;
        this.succeeded = succeeded;
        this.attemptedAt = attemptedAt;
    }
}
