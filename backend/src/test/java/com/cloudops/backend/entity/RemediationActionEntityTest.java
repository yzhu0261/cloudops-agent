package com.cloudops.backend.entity;

import com.cloudops.backend.enums.RemediationActionType;
import com.cloudops.backend.enums.RemediationStatus;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RemediationActionEntityTest {

    private RemediationActionEntity proposal() {
        return new RemediationActionEntity(UUID.randomUUID(), "SaveWorkout",
                RemediationActionType.ROLLBACK_ALIAS, "live", "3", "2",
                RemediationStatus.DRY_RUN, "test reason");
    }

    @Test
    void newProposalHasNoDecision() {
        RemediationActionEntity action = proposal();

        assertEquals(RemediationStatus.DRY_RUN, action.getStatus());
        assertNull(action.getDecidedAt());
        assertNull(action.getDecidedBy());
    }

    @Test
    void approveRecordsWhoAndWhen() {
        RemediationActionEntity action = proposal();

        action.approve(" angelo ", "deployment matches the errors");

        assertEquals(RemediationStatus.APPROVED, action.getStatus());
        assertEquals("angelo", action.getDecidedBy());
        assertEquals("deployment matches the errors", action.getDecisionNote());
        assertNotNull(action.getDecidedAt());
    }

    @Test
    void rejectRecordsTheDecision() {
        RemediationActionEntity action = proposal();

        action.reject("angelo", null);

        assertEquals(RemediationStatus.REJECTED, action.getStatus());
        assertNotNull(action.getDecidedAt());
    }

    @Test
    void aDecisionCannotBeChanged() {
        RemediationActionEntity approved = proposal();
        approved.approve("angelo", null);
        RemediationActionEntity rejected = proposal();
        rejected.reject("angelo", null);

        assertThrows(IllegalStateException.class, () -> approved.reject("angelo", null));
        assertThrows(IllegalStateException.class, () -> approved.approve("angelo", null));
        assertThrows(IllegalStateException.class, () -> rejected.approve("angelo", null));
    }

    @Test
    void decidedByIsRequired() {
        RemediationActionEntity action = proposal();

        assertThrows(IllegalArgumentException.class, () -> action.approve("  ", null));
        assertEquals(RemediationStatus.DRY_RUN, action.getStatus());
    }
}