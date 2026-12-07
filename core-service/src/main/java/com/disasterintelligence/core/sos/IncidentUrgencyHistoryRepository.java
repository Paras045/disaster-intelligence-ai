package com.disasterintelligence.core.sos;

import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.UUID;

public interface IncidentUrgencyHistoryRepository
        extends Repository<IncidentUrgencyHistory, UUID> {

    IncidentUrgencyHistory save(IncidentUrgencyHistory history);

    List<IncidentUrgencyHistory> findByIncidentIdOrderByChangedAtAsc(UUID incidentId);
}
