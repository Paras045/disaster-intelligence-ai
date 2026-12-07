package com.disasterintelligence.core.sos;

import com.disasterintelligence.core.analytics.AnalyticsSnapshotService;
import com.disasterintelligence.core.analytics.AnalyticsServiceUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class SosReportProcessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(SosReportProcessor.class);

    private final SosIncidentRepository incidents;
    private final SosReportRepository reports;
    private final IncidentUrgencyHistoryRepository urgencyHistory;
    private final SosUrgencyPolicy urgencyPolicy;
    private final SosMergeProperties mergeProperties;
    private final AnalyticsSnapshotService analyticsSnapshots;
    private final GeometryFactory geometryFactory = new GeometryFactory(new PrecisionModel(), 4326);

    public SosReportProcessor(
            SosIncidentRepository incidents,
            SosReportRepository reports,
            IncidentUrgencyHistoryRepository urgencyHistory,
            SosUrgencyPolicy urgencyPolicy,
            SosMergeProperties mergeProperties,
            AnalyticsSnapshotService analyticsSnapshots
    ) {
        this.incidents = incidents;
        this.reports = reports;
        this.urgencyHistory = urgencyHistory;
        this.urgencyPolicy = urgencyPolicy;
        this.mergeProperties = mergeProperties;
        this.analyticsSnapshots = analyticsSnapshots;
    }

    @Transactional
    public UUID process(SosReportMessage message) {
        SosReport existingReport = reports.findById(message.reportId()).orElse(null);
        if (existingReport != null) {
            return existingReport.getIncidentId();
        }

        Point location = geometryFactory.createPoint(new Coordinate(
                message.longitude().doubleValue(),
                message.latitude().doubleValue()
        ));
        SosIncident incident = incidents.findOpenNearbyForUpdate(
                        message.category().name(),
                        message.longitude().doubleValue(),
                        message.latitude().doubleValue(),
                        mergeProperties.radiusMeters()
                )
                .orElse(null);

        if (incident == null) {
            incident = createIncident(message, location);
        } else {
            mergeReport(incident, message);
        }
        reports.save(new SosReport(
                message.reportId(),
                incident.getId(),
                message.reporterId(),
                message.notes(),
                message.phoneNumber(),
                message.unverified()
        ));
        return incident.getId();
    }

    private SosIncident createIncident(SosReportMessage message, Point location) {
        long affectedCount = message.peopleInGroup();
        SosUrgency urgency = urgencyPolicy.assess(message.category(), affectedCount);
        SosIncident incident = new SosIncident(
                message.reporterId(),
                message.category(),
                message.notes(),
                location,
                affectedCount,
                urgency
        );
        incident.setAnalyticsSnapshot(captureAnalyticsSnapshot(location, message.reportId()));
        return incidents.save(incident);
    }

    private Map<String, Object> captureAnalyticsSnapshot(Point location, UUID reportId) {
        try {
            return analyticsSnapshots.capture(location);
        } catch (AnalyticsServiceUnavailableException exception) {
            LOGGER.warn(
                    "Analytics enrichment failed for SOS report {}; incident will still be created",
                    reportId,
                    exception
            );
            Map<String, Object> fallback = new LinkedHashMap<>();
            fallback.put("status", "UNAVAILABLE");
            fallback.put("captured_at", Instant.now().toString());
            fallback.put(
                    "error",
                    "Analytics service unavailable; incident created without analytics data"
            );
            return fallback;
        }
    }

    private void mergeReport(SosIncident incident, SosReportMessage message) {
        long previousCount = incident.getAffectedCount();
        incident.addAffectedPeople(message.peopleInGroup());
        SosUrgency assessedUrgency = urgencyPolicy.assess(
                message.category(),
                incident.getAffectedCount()
        );
        SosUrgency currentUrgency = incident.getUrgency();
        if (assessedUrgency.outranks(currentUrgency)) {
            incident.setUrgency(assessedUrgency);
            urgencyHistory.save(new IncidentUrgencyHistory(
                    incident.getId(),
                    currentUrgency,
                    assessedUrgency,
                    urgencyPolicy.escalationReason(
                            message.category(),
                            previousCount,
                            incident.getAffectedCount(),
                            assessedUrgency
                    ),
                    message.reporterId()
            ));
        }
    }
}
