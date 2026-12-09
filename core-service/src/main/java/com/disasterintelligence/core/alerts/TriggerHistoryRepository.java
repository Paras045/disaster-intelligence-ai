package com.disasterintelligence.core.alerts;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface TriggerHistoryRepository extends JpaRepository<TriggerHistory, UUID> {

    Optional<TriggerHistory>
    findFirstBySubjectTypeAndSubjectIdAndHazardAndTriggerLevelNotOrderByComputedAtDesc(
            String subjectType,
            String subjectId,
            String hazard,
            String excludedLevel
    );
}
