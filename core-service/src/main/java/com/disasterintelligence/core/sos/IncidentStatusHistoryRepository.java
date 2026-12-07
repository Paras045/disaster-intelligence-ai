package com.disasterintelligence.core.sos;

import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.UUID;

public interface IncidentStatusHistoryRepository
        extends Repository<IncidentStatusHistory, UUID> {

    IncidentStatusHistory save(IncidentStatusHistory history);

    List<IncidentStatusHistory> findByIncidentIdOrderByChangedAtAsc(UUID incidentId);
}
