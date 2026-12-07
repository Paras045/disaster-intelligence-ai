package com.disasterintelligence.core.sos;

import com.disasterintelligence.core.user.UserAccount;
import com.disasterintelligence.core.user.UserRepository;
import com.disasterintelligence.core.user.UserRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SosIncidentServiceTest {

    @Mock
    private SosIncidentRepository incidents;

    @Mock
    private SosReportRepository reports;

    @Mock
    private IncidentStatusHistoryRepository statusHistory;

    @Mock
    private IncidentUrgencyHistoryRepository urgencyHistory;

    @Mock
    private UserRepository users;

    @InjectMocks
    private SosIncidentService service;

    @Test
    void illegalTransitionIsRejectedWithoutWritingHistory() {
        UserAccount admin = user(UserRole.COMMAND_ADMIN);
        SosIncident incident = incident();
        when(users.findByEmail(admin.getEmail())).thenReturn(Optional.of(admin));
        when(incidents.findByIdForUpdate(incident.getId())).thenReturn(Optional.of(incident));

        assertThrows(IllegalSosStatusTransitionException.class, () -> service.transition(
                incident.getId(),
                new SosStatusUpdateRequest(SosIncidentStatus.RESCUED, null, null),
                admin.getEmail()
        ));

        verify(statusHistory, org.mockito.Mockito.never()).save(any());
        assertEquals(SosIncidentStatus.SOS_RECEIVED, incident.getStatus());
    }

    @Test
    void validTransitionRecordsActorRoleAndPreviousStatus() {
        UserAccount admin = user(UserRole.COMMAND_ADMIN);
        SosIncident incident = incident();
        when(users.findByEmail(admin.getEmail())).thenReturn(Optional.of(admin));
        when(incidents.findByIdForUpdate(incident.getId())).thenReturn(Optional.of(incident));
        when(reports.findByIncidentIdOrderByCreatedAtAsc(incident.getId())).thenReturn(List.of());
        when(statusHistory.findByIncidentIdOrderByChangedAtAsc(incident.getId()))
                .thenReturn(List.of());
        when(urgencyHistory.findByIncidentIdOrderByChangedAtAsc(incident.getId()))
                .thenReturn(List.of());

        SosIncidentResponse response = service.transition(
                incident.getId(),
                new SosStatusUpdateRequest(SosIncidentStatus.TRIAGED, null, "Reviewed"),
                admin.getEmail()
        );

        assertEquals(SosIncidentStatus.TRIAGED, response.status());
        ArgumentCaptor<IncidentStatusHistory> history =
                ArgumentCaptor.forClass(IncidentStatusHistory.class);
        verify(statusHistory).save(history.capture());
        assertEquals(SosIncidentStatus.SOS_RECEIVED.name(),
                history.getValue().getPreviousStatus());
        assertEquals(SosIncidentStatus.TRIAGED.name(), history.getValue().getNewStatus());
        assertEquals(admin.getId(), history.getValue().getChangedBy());
        assertEquals(UserRole.COMMAND_ADMIN, history.getValue().getChangedByRole());
    }

    @Test
    void nonAdminCannotTriageIncident() {
        UserAccount rescueTeam = user(UserRole.RESCUE_TEAM);
        SosIncident incident = incident();
        when(users.findByEmail(rescueTeam.getEmail())).thenReturn(Optional.of(rescueTeam));
        when(incidents.findByIdForUpdate(incident.getId())).thenReturn(Optional.of(incident));

        assertThrows(AccessDeniedException.class, () -> service.transition(
                incident.getId(),
                new SosStatusUpdateRequest(SosIncidentStatus.TRIAGED, null, null),
                rescueTeam.getEmail()
        ));
    }

    private UserAccount user(UserRole role) {
        return new UserAccount(role.name().toLowerCase() + "@example.test", "test-hash", role);
    }

    private SosIncident incident() {
        Point location = new GeometryFactory(new PrecisionModel(), 4326)
                .createPoint(new Coordinate(0, 0));
        return new SosIncident(null, SosCategory.FOOD_WATER, null, location, 1, SosUrgency.LOW);
    }
}
