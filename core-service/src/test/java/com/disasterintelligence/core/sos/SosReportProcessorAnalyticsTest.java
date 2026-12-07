package com.disasterintelligence.core.sos;

import com.disasterintelligence.core.analytics.AnalyticsServiceUnavailableException;
import com.disasterintelligence.core.analytics.AnalyticsSnapshotService;
import com.disasterintelligence.core.analytics.AnalyticsServiceClient;
import com.disasterintelligence.core.river.NearestRiverStation;
import com.disasterintelligence.core.river.RiverStationRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SosReportProcessorAnalyticsTest {

    @Mock
    private SosIncidentRepository incidents;
    @Mock
    private SosReportRepository reports;
    @Mock
    private IncidentUrgencyHistoryRepository urgencyHistory;
    @Mock
    private SosUrgencyPolicy urgencyPolicy;
    @Mock
    private AnalyticsServiceClient analyticsClient;
    @Mock
    private RiverStationRepository stations;

    private SosReportProcessor processor;

    @BeforeEach
    void setUp() {
        processor = new SosReportProcessor(
                incidents,
                reports,
                urgencyHistory,
                urgencyPolicy,
                new SosMergeProperties(100),
                new AnalyticsSnapshotService(stations, analyticsClient, new ObjectMapper())
        );
    }

    @Test
    void createsIncidentWhenAnalyticsServiceIsUnavailable() {
        UUID reportId = UUID.randomUUID();
        UUID reporterId = UUID.randomUUID();
        SosReportMessage message = new SosReportMessage(
                reportId,
                reporterId,
                SosCategory.MEDICAL,
                new BigDecimal("19.07"),
                new BigDecimal("72.87"),
                1,
                "Needs assistance",
                null,
                false
        );
        UUID stationId = UUID.randomUUID();
        when(reports.findById(reportId)).thenReturn(Optional.empty());
        when(incidents.findOpenNearbyForUpdate(
                eq("MEDICAL"),
                anyDouble(),
                anyDouble(),
                anyDouble()
        )).thenReturn(Optional.empty());
        when(urgencyPolicy.assess(SosCategory.MEDICAL, 1)).thenReturn(SosUrgency.LOW);
        NearestRiverStation nearest = mock(NearestRiverStation.class);
        when(nearest.getStationId()).thenReturn(stationId);
        when(nearest.getStationName()).thenReturn("Aheri (Gudem Bridge)");
        when(nearest.getDistanceMeters()).thenReturn(1234.0);
        when(stations.findNearest(72.87, 19.07)).thenReturn(Optional.of(nearest));
        when(analyticsClient.get("/live/stations/{stationName}", "Aheri (Gudem Bridge)"))
                .thenThrow(
                        new AnalyticsServiceUnavailableException(
                                new IOException("connection refused")
                        )
                );
        when(analyticsClient.post("/predict/stations/{stationName}", "Aheri (Gudem Bridge)"))
                .thenThrow(
                        new AnalyticsServiceUnavailableException(
                                new IOException("connection refused")
                        )
                );
        when(incidents.save(any(SosIncident.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UUID incidentId = processor.process(message);

        ArgumentCaptor<SosIncident> incidentCaptor = ArgumentCaptor.forClass(SosIncident.class);
        verify(incidents).save(incidentCaptor.capture());
        verify(reports).save(any(SosReport.class));
        verify(stations).findNearest(72.87, 19.07);
        SosIncident created = incidentCaptor.getValue();
        assertThat(incidentId).isEqualTo(created.getId());
        assertThat(created.getAnalyticsSnapshot())
                .containsEntry("status", "UNAVAILABLE")
                .containsEntry("station_id", stationId.toString())
                .containsEntry("station_name", "Aheri (Gudem Bridge)")
                .containsEntry("distance_km", 1.234)
                .containsKey("captured_at")
                .containsKey("errors");
    }
}
