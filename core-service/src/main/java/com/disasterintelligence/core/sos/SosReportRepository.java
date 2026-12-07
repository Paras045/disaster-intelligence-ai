package com.disasterintelligence.core.sos;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SosReportRepository extends JpaRepository<SosReport, UUID> {

    List<SosReport> findByIncidentIdOrderByCreatedAtAsc(UUID incidentId);
}
