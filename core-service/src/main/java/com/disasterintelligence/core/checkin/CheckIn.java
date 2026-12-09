package com.disasterintelligence.core.checkin;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "check_ins")
public class CheckIn {

    @Id
    private UUID id;

    @Column(name = "phone_reference_hash", nullable = false, unique = true, length = 64)
    private String phoneReferenceHash;

    @Column(name = "name_phone_hash", length = 64)
    private String namePhoneHash;

    @Column(name = "shelter_id")
    private UUID shelterId;

    @Column(nullable = false, length = 16)
    private String status;

    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(nullable = false, columnDefinition = "geography(Point, 4326)")
    private Point location;

    @Column(name = "checked_in_at", nullable = false)
    private Instant checkedInAt;

    @Column(name = "checked_out_at")
    private Instant checkedOutAt;

    protected CheckIn() {
    }

    public CheckIn(UUID id, String phoneReferenceHash, Point location) {
        this(id, phoneReferenceHash, null, location, null);
    }

    public CheckIn(
            UUID id,
            String phoneReferenceHash,
            Point location,
            UUID shelterId
    ) {
        this(id, phoneReferenceHash, null, location, shelterId);
    }

    public CheckIn(
            UUID id,
            String phoneReferenceHash,
            String namePhoneHash,
            Point location,
            UUID shelterId
    ) {
        this.id = id;
        this.phoneReferenceHash = phoneReferenceHash;
        this.namePhoneHash = namePhoneHash;
        this.shelterId = shelterId;
        this.status = "SAFE";
        this.location = location;
        this.checkedInAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getStatus() {
        return status;
    }

    public Instant getCheckedInAt() {
        return checkedInAt;
    }

    public UUID getShelterId() {
        return shelterId;
    }
}
