package com.disasterintelligence.core.shelter;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "shelters")
public class Shelter {

    @Id
    private UUID id;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String address;

    @Column(nullable = false, columnDefinition = "geography(Point, 4326)")
    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    private Point location;

    @Column(nullable = false)
    private int capacity;

    @Column(name = "available_beds", nullable = false)
    private int availableBeds;

    @Column(name = "manager_id")
    private UUID managerId;

    @Column(name = "food_packets_current")
    private Integer foodPacketsCurrent;

    @Column(name = "food_packets_capacity")
    private Integer foodPacketsCapacity;

    @Column(name = "medical_kits_current")
    private Integer medicalKitsCurrent;

    @Column(name = "medical_kits_capacity")
    private Integer medicalKitsCapacity;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Shelter() {
    }

    public Shelter(
            String name,
            String address,
            Point location,
            int capacity,
            int availableBeds,
            UUID managerId
    ) {
        this(name, address, location, capacity, availableBeds, managerId, null, null, null, null);
    }

    public Shelter(
            String name,
            String address,
            Point location,
            int capacity,
            int availableBeds,
            UUID managerId,
            Integer foodPacketsCurrent,
            Integer foodPacketsCapacity,
            Integer medicalKitsCurrent,
            Integer medicalKitsCapacity
    ) {
        this.id = UUID.randomUUID();
        updateDetails(
                name,
                address,
                location,
                capacity,
                availableBeds,
                managerId,
                foodPacketsCurrent,
                foodPacketsCapacity,
                medicalKitsCurrent,
                medicalKitsCapacity
        );
    }

    public void updateDetails(
            String name,
            String address,
            Point location,
            int capacity,
            int availableBeds,
            UUID managerId
    ) {
        updateDetails(
                name,
                address,
                location,
                capacity,
                availableBeds,
                managerId,
                foodPacketsCurrent,
                foodPacketsCapacity,
                medicalKitsCurrent,
                medicalKitsCapacity
        );
    }

    public void updateDetails(
            String name,
            String address,
            Point location,
            int capacity,
            int availableBeds,
            UUID managerId,
            Integer foodPacketsCurrent,
            Integer foodPacketsCapacity,
            Integer medicalKitsCurrent,
            Integer medicalKitsCapacity
    ) {
        this.name = name;
        this.address = address;
        this.location = location;
        this.capacity = capacity;
        this.availableBeds = availableBeds;
        this.managerId = managerId;
        this.foodPacketsCurrent = foodPacketsCurrent;
        this.foodPacketsCapacity = foodPacketsCapacity;
        this.medicalKitsCurrent = medicalKitsCurrent;
        this.medicalKitsCapacity = medicalKitsCapacity;
    }

    public void reserveBeds(int count) {
        availableBeds -= count;
    }

    @PrePersist
    void setCreationTimestamps() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void updateTimestamp() {
        updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getAddress() {
        return address;
    }

    public Point getLocation() {
        return location;
    }

    public int getCapacity() {
        return capacity;
    }

    public int getAvailableBeds() {
        return availableBeds;
    }

    public UUID getManagerId() {
        return managerId;
    }

    public Integer getFoodPacketsCurrent() {
        return foodPacketsCurrent;
    }

    public Integer getFoodPacketsCapacity() {
        return foodPacketsCapacity;
    }

    public Integer getMedicalKitsCurrent() {
        return medicalKitsCurrent;
    }

    public Integer getMedicalKitsCapacity() {
        return medicalKitsCapacity;
    }
}
