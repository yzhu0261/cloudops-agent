package com.cloudops.backend.service;

import com.cloudops.backend.dto.RemediationActionResponse;
import com.cloudops.backend.dto.RemediationDecisionRequest;
import com.cloudops.backend.entity.RemediationActionEntity;
import com.cloudops.backend.enums.RemediationActionType;
import com.cloudops.backend.enums.RemediationStatus;
import com.cloudops.backend.repository.RemediationActionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RemediationServiceTest {

    private final RemediationActionRepository repository = mock(RemediationActionRepository.class);
    private final RemediationService service = new RemediationService(repository);

    private RemediationActionEntity proposal() {
        return new RemediationActionEntity(UUID.randomUUID(), "SaveWorkout",
                RemediationActionType.ROLLBACK_ALIAS, "live", "3", "2",
                RemediationStatus.DRY_RUN, "test reason");
    }

    @Test
    void approveChangesTheStatusAndReturnsTheDecision() {
        RemediationActionEntity action = proposal();
        when(repository.findById(action.getId())).thenReturn(Optional.of(action));

        RemediationActionResponse response = service.approve(action.getId(),
                new RemediationDecisionRequest("angelo", "matches the deployment"));

        assertEquals(RemediationStatus.APPROVED, response.status());
        assertEquals("angelo", response.decidedBy());
        assertEquals("3", response.fromVersion());
        assertEquals("2", response.toVersion());
    }

    @Test
    void rejectChangesTheStatus() {
        RemediationActionEntity action = proposal();
        when(repository.findById(action.getId())).thenReturn(Optional.of(action));

        RemediationActionResponse response = service.reject(action.getId(),
                new RemediationDecisionRequest("angelo", null));

        assertEquals(RemediationStatus.REJECTED, response.status());
    }

    @Test
    void unknownIdIsNotFound() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.empty());

        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> service.approve(id, new RemediationDecisionRequest("angelo", null)));

        assertEquals(HttpStatus.NOT_FOUND, e.getStatusCode());
    }

    @Test
    void decidingTwiceIsAConflict() {
        RemediationActionEntity action = proposal();
        action.reject("angelo", null);
        when(repository.findById(action.getId())).thenReturn(Optional.of(action));

        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> service.approve(action.getId(), new RemediationDecisionRequest("angelo", null)));

        assertEquals(HttpStatus.CONFLICT, e.getStatusCode());
        assertEquals(RemediationStatus.REJECTED, action.getStatus());
    }

    @Test
    void listCanBeFilteredByStatus() {
        when(repository.findByStatusOrderByCreatedAtDesc(RemediationStatus.DRY_RUN))
                .thenReturn(List.of(proposal()));

        List<RemediationActionResponse> pending = service.findAll(RemediationStatus.DRY_RUN);

        assertEquals(1, pending.size());
        verify(repository).findByStatusOrderByCreatedAtDesc(RemediationStatus.DRY_RUN);
    }
}