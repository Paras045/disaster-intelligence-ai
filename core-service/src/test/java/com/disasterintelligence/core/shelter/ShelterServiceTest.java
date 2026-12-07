package com.disasterintelligence.core.shelter;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShelterServiceTest {

    @Mock
    private ShelterRepository shelterRepository;

    @InjectMocks
    private ShelterService shelterService;

    @Test
    void reservationDecrementsBedsFromLockedShelter() {
        Shelter shelter = shelter(2);
        UUID id = shelter.getId();
        when(shelterRepository.findByIdForUpdate(id)).thenReturn(Optional.of(shelter));

        ShelterResponse response = shelterService.reserveBeds(id, 1);

        assertEquals(1, response.availableBeds());
        verify(shelterRepository).findByIdForUpdate(id);
    }

    @Test
    void reservationWithInsufficientBedsDoesNotChangeAvailability() {
        Shelter shelter = shelter(0);
        UUID id = shelter.getId();
        when(shelterRepository.findByIdForUpdate(id)).thenReturn(Optional.of(shelter));

        assertThrows(InsufficientBedsException.class,
                () -> shelterService.reserveBeds(id, 1));

        assertEquals(0, shelter.getAvailableBeds());
        verify(shelterRepository).findByIdForUpdate(id);
    }

    private Shelter shelter(int availableBeds) {
        Point location = new GeometryFactory(new PrecisionModel(), 4326)
                .createPoint(new Coordinate(-0.1, 51.5));
        return new Shelter("Test shelter", "Test address", location, 10, availableBeds, null);
    }
}
