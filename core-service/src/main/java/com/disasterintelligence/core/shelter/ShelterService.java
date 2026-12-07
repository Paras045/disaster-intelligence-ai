package com.disasterintelligence.core.shelter;

import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class ShelterService {

    private final ShelterRepository shelters;
    private final GeometryFactory geometryFactory = new GeometryFactory(new PrecisionModel(), 4326);

    public ShelterService(ShelterRepository shelters) {
        this.shelters = shelters;
    }

    @Transactional(readOnly = true)
    public List<ShelterResponse> findAll() {
        return shelters.findAll().stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ShelterResponse findById(UUID id) {
        return toResponse(findShelter(id));
    }

    @Transactional
    public ShelterResponse create(ShelterRequest request) {
        Shelter shelter = new Shelter(
                request.name(),
                request.address(),
                point(request),
                request.capacity(),
                request.availableBeds(),
                request.managerId(),
                request.foodPacketsCurrent(),
                request.foodPacketsCapacity(),
                request.medicalKitsCurrent(),
                request.medicalKitsCapacity()
        );
        return toResponse(shelters.save(shelter));
    }

    @Transactional
    public ShelterResponse update(UUID id, ShelterRequest request) {
        Shelter shelter = findShelterForUpdate(id);
        shelter.updateDetails(
                request.name(),
                request.address(),
                point(request),
                request.capacity(),
                request.availableBeds(),
                request.managerId(),
                request.foodPacketsCurrent(),
                request.foodPacketsCapacity(),
                request.medicalKitsCurrent(),
                request.medicalKitsCapacity()
        );
        return toResponse(shelter);
    }

    @Transactional
    public void delete(UUID id) {
        shelters.delete(findShelterForUpdate(id));
    }

    @Transactional
    public ShelterResponse reserveBeds(UUID id, int count) {
        Shelter shelter = findShelterForUpdate(id);
        if (shelter.getAvailableBeds() < count) {
            throw new InsufficientBedsException();
        }
        shelter.reserveBeds(count);
        return toResponse(shelter);
    }

    @Transactional(readOnly = true)
    public List<NearbyShelterResponse> findNearbyWithOpenBeds(
            double latitude,
            double longitude,
            double radiusMeters
    ) {
        return shelters.findNearbyWithOpenBeds(latitude, longitude, radiusMeters).stream()
                .map(shelter -> new NearbyShelterResponse(
                        shelter.getId(),
                        shelter.getName(),
                        shelter.getAddress(),
                        shelter.getCapacity(),
                        shelter.getAvailableBeds(),
                        shelter.getManagerId(),
                        shelter.getDistanceMeters()
                ))
                .toList();
    }

    private Shelter findShelter(UUID id) {
        return shelters.findById(id).orElseThrow(ShelterNotFoundException::new);
    }

    private Shelter findShelterForUpdate(UUID id) {
        return shelters.findByIdForUpdate(id).orElseThrow(ShelterNotFoundException::new);
    }

    private Point point(ShelterRequest request) {
        return geometryFactory.createPoint(new Coordinate(
                request.longitude().doubleValue(),
                request.latitude().doubleValue()
        ));
    }

    private ShelterResponse toResponse(Shelter shelter) {
        Point location = shelter.getLocation();
        return new ShelterResponse(
                shelter.getId(),
                shelter.getName(),
                shelter.getAddress(),
                location.getY(),
                location.getX(),
                shelter.getCapacity(),
                shelter.getAvailableBeds(),
                shelter.getManagerId(),
                shelter.getFoodPacketsCurrent(),
                shelter.getFoodPacketsCapacity(),
                shelter.getMedicalKitsCurrent(),
                shelter.getMedicalKitsCapacity()
        );
    }
}
