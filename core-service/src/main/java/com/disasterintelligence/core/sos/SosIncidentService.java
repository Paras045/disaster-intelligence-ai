package com.disasterintelligence.core.sos;

import com.disasterintelligence.core.user.UserAccount;
import com.disasterintelligence.core.user.UserRepository;
import com.disasterintelligence.core.user.UserRole;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class SosIncidentService {

    private final SosIncidentRepository incidents;
    private final SosReportRepository reports;
    private final IncidentStatusHistoryRepository statusHistory;
    private final IncidentUrgencyHistoryRepository urgencyHistory;
    private final UserRepository users;

    public SosIncidentService(
            SosIncidentRepository incidents,
            SosReportRepository reports,
            IncidentStatusHistoryRepository statusHistory,
            IncidentUrgencyHistoryRepository urgencyHistory,
            UserRepository users
    ) {
        this.incidents = incidents;
        this.reports = reports;
        this.statusHistory = statusHistory;
        this.urgencyHistory = urgencyHistory;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public SosIncidentResponse getIncident(UUID incidentId, String actorEmail) {
        UserAccount actor = findActiveUser(actorEmail);
        SosIncident incident = findIncident(incidentId);
        requireIncidentAccess(actor, incident);
        return toResponse(incident);
    }

    @Transactional
    public SosIncidentResponse transition(
            UUID incidentId,
            SosStatusUpdateRequest request,
            String actorEmail
    ) {
        UserAccount actor = findActiveUser(actorEmail);
        SosIncident incident = incidents.findByIdForUpdate(incidentId)
                .orElseThrow(SosIncidentNotFoundException::new);
        if (incident.getCategory() == null || incident.getAffectedCount() == null) {
            throw new SosIncidentNotFoundException();
        }
        SosIncidentStatus currentStatus = incident.getStatus();
        SosIncidentStatus newStatus = request.status();

        if (!isLegalTransition(currentStatus, newStatus)) {
            throw new IllegalSosStatusTransitionException();
        }
        requireTransitionPermission(actor, incident, currentStatus, newStatus);
        validateStatusRequest(incident, request);

        if (newStatus == SosIncidentStatus.TEAM_DISPATCHED) {
            incident.assignTeam(request.assignedTeamId());
        }
        incident.transitionTo(newStatus);
        statusHistory.save(new IncidentStatusHistory(
                incident.getId(),
                currentStatus,
                newStatus,
                actor.getId(),
                actor.getRole(),
                normalizeNote(request.note())
        ));
        return toResponse(incident);
    }

    @Transactional
    public SosIncidentResponse changeUrgency(
            UUID incidentId,
            SosUrgencyUpdateRequest request,
            String actorEmail
    ) {
        UserAccount actor = findActiveUser(actorEmail);
        if (actor.getRole() != UserRole.COMMAND_ADMIN) {
            throw new AccessDeniedException("Only a command admin can change SOS urgency");
        }
        SosIncident incident = incidents.findByIdForUpdate(incidentId)
                .orElseThrow(SosIncidentNotFoundException::new);
        if (incident.getUrgency() == null || incident.getCategory() == null) {
            throw new SosIncidentNotFoundException();
        }
        if (incident.getUrgency() == request.urgency()) {
            throw new SosUrgencyChangeException();
        }
        urgencyHistory.save(new IncidentUrgencyHistory(
                incident.getId(),
                incident.getUrgency(),
                request.urgency(),
                request.reason().trim(),
                actor.getId()
        ));
        incident.setUrgency(request.urgency());
        return toResponse(incident);
    }

    private boolean isLegalTransition(
            SosIncidentStatus currentStatus,
            SosIncidentStatus newStatus
    ) {
        return switch (currentStatus) {
            case SOS_RECEIVED -> newStatus == SosIncidentStatus.TRIAGED
                    || newStatus == SosIncidentStatus.FALSE_ALARM;
            case TRIAGED -> newStatus == SosIncidentStatus.TEAM_DISPATCHED
                    || newStatus == SosIncidentStatus.FALSE_ALARM;
            case TEAM_DISPATCHED -> newStatus == SosIncidentStatus.RESCUED
                    || newStatus == SosIncidentStatus.FALSE_ALARM;
            case RESCUED, FALSE_ALARM -> false;
        };
    }

    private void requireTransitionPermission(
            UserAccount actor,
            SosIncident incident,
            SosIncidentStatus currentStatus,
            SosIncidentStatus newStatus
    ) {
        if (currentStatus == SosIncidentStatus.SOS_RECEIVED
                || currentStatus == SosIncidentStatus.TRIAGED
                && newStatus == SosIncidentStatus.FALSE_ALARM) {
            requireCommandAdmin(actor);
            return;
        }
        if (currentStatus == SosIncidentStatus.TRIAGED
                && newStatus == SosIncidentStatus.TEAM_DISPATCHED) {
            requireCommandAdmin(actor);
            return;
        }
        if (currentStatus == SosIncidentStatus.TEAM_DISPATCHED
                && actor.getRole() == UserRole.COMMAND_ADMIN) {
            return;
        }
        if (currentStatus == SosIncidentStatus.TEAM_DISPATCHED
                && actor.getRole() == UserRole.RESCUE_TEAM
                && actor.getId().equals(incident.getAssignedTeamId())) {
            return;
        }
        throw new AccessDeniedException("User is not allowed to perform this SOS transition");
    }

    private void validateStatusRequest(
            SosIncident incident,
            SosStatusUpdateRequest request
    ) {
        if (request.status() == SosIncidentStatus.TEAM_DISPATCHED) {
            if (request.assignedTeamId() == null) {
                throw new InvalidRescueTeamException();
            }
            users.findById(request.assignedTeamId())
                    .filter(UserAccount::isEnabled)
                    .filter(user -> user.getRole() == UserRole.RESCUE_TEAM)
                    .orElseThrow(InvalidRescueTeamException::new);
        } else if (request.assignedTeamId() != null) {
            throw new InvalidRescueTeamException();
        }

        if (request.status() == SosIncidentStatus.FALSE_ALARM
                && (request.note() == null || request.note().isBlank())) {
            throw new SosFalseAlarmReasonRequiredException();
        }
    }

    private void requireCommandAdmin(UserAccount actor) {
        if (actor.getRole() != UserRole.COMMAND_ADMIN) {
            throw new AccessDeniedException("Only a command admin can perform this transition");
        }
    }

    private void requireIncidentAccess(UserAccount actor, SosIncident incident) {
        if (actor.getRole() == UserRole.COMMAND_ADMIN) {
            return;
        }
        if (actor.getRole() != UserRole.RESCUE_TEAM
                || !actor.getId().equals(incident.getAssignedTeamId())) {
            throw new AccessDeniedException("User is not assigned to this SOS incident");
        }
    }

    private SosIncident findIncident(UUID incidentId) {
        SosIncident incident = incidents.findById(incidentId)
                .orElseThrow(SosIncidentNotFoundException::new);
        if (incident.getCategory() == null || incident.getAffectedCount() == null) {
            throw new SosIncidentNotFoundException();
        }
        return incident;
    }

    private UserAccount findActiveUser(String email) {
        return users.findByEmail(email.trim().toLowerCase(Locale.ROOT))
                .filter(UserAccount::isEnabled)
                .orElseThrow(() -> new AccessDeniedException("Active user account is required"));
    }

    private SosIncidentResponse toResponse(SosIncident incident) {
        return new SosIncidentResponse(
                incident.getId(),
                incident.getCategory(),
                incident.getStatus(),
                incident.getUrgency(),
                incident.getAffectedCount(),
                incident.getLocation().getY(),
                incident.getLocation().getX(),
                incident.getAssignedTeamId(),
                reports.findByIncidentIdOrderByCreatedAtAsc(incident.getId()).stream()
                        .map(report -> new SosIncidentResponse.Report(
                                report.getId(),
                                report.getReporterId(),
                                report.getPhoneNumber(),
                                report.getUnverified(),
                                report.getNotes(),
                                report.getCreatedAt()
                        ))
                        .toList(),
                statusHistory.findByIncidentIdOrderByChangedAtAsc(incident.getId()).stream()
                        .map(change -> new SosIncidentResponse.StatusChange(
                                change.getPreviousStatus(),
                                change.getNewStatus(),
                                change.getChangedBy(),
                                change.getChangedByRole() == null
                                        ? null
                                        : change.getChangedByRole().name(),
                                change.getNote(),
                                change.getChangedAt()
                        ))
                        .toList(),
                urgencyHistory.findByIncidentIdOrderByChangedAtAsc(incident.getId()).stream()
                        .map(change -> new SosIncidentResponse.UrgencyChange(
                                change.getPreviousUrgency(),
                                change.getNewUrgency(),
                                change.getReason(),
                                change.getChangedBy(),
                                change.getChangedAt()
                        ))
                        .toList(),
                incident.getAnalyticsSnapshot()
        );
    }

    private String normalizeNote(String note) {
        return note == null || note.isBlank() ? null : note.trim();
    }
}
