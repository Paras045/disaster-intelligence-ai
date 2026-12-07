package com.disasterintelligence.core.sos;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SosUrgencyPolicyTest {

    private final SosUrgencyPolicy policy = new SosUrgencyPolicy(new SosUrgencyProperties(
            "Prototype rules, not an official triage standard",
            4,
            5,
            10,
            5,
            Set.of(SosCategory.MEDICAL, SosCategory.TRAPPED_FLOOD)
    ));

    @Test
    void appliesCountThresholdsAndCategoryMinimums() {
        assertEquals(SosUrgency.LOW, policy.assess(SosCategory.FOOD_WATER, 4));
        assertEquals(SosUrgency.HIGH, policy.assess(SosCategory.FOOD_WATER, 5));
        assertEquals(SosUrgency.CRITICAL, policy.assess(SosCategory.FOOD_WATER, 10));
        assertEquals(SosUrgency.HIGH, policy.assess(SosCategory.MEDICAL, 1));
        assertEquals(SosUrgency.CRITICAL, policy.assess(SosCategory.TRAPPED_FLOOD, 5));
    }
}
