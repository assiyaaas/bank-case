package com.example.bankcase;

import com.example.bankcase.config.CaseService;
import com.example.bankcase.domain.CaseId;
import com.example.bankcase.domain.CaseNotifier;
import com.example.bankcase.domain.CaseNumber;
import com.example.bankcase.domain.CaseStatus;
import com.example.bankcase.domain.CaseStopRule;
import com.example.bankcase.domain.CaseView;
import com.example.bankcase.domain.DownstreamRejected;
import com.example.bankcase.domain.DownstreamUnavailable;
import com.example.bankcase.domain.Rule;
import com.example.bankcase.domain.RuleChain;
import com.example.bankcase.domain.TransitionRule;
import com.example.bankcase.persistence.CaseEntity;
import com.example.bankcase.persistence.CaseJpa;
import com.example.bankcase.persistence.CaseMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CaseServiceDownstreamTest {

    private final CaseNotifier notifier = mock(CaseNotifier.class);
    private final CaseJpa cases = mock(CaseJpa.class);
    private final Rule rules = new RuleChain(List.of(new CaseStopRule(), new TransitionRule()));
    private final CaseService service = new CaseService(rules, notifier, cases);
    private final CaseId id = CaseId.newId();

    private CaseEntity row(CaseStatus status) {
        CaseEntity row = CaseMapper.toEntity(id, new CaseNumber("CASE-DS-1"), status, "Card blocked");
        when(cases.find(id.value())).thenReturn(Optional.of(row));
        return row;
    }

    @Test
    void timeoutStillResolves() {
        CaseEntity row = row(new CaseStatus.InProgress());
        doThrow(new DownstreamUnavailable("downstream timeout")).when(notifier).caseMoved(any(), any());

        CaseView view = service.resolve(id, "asiya");

        assertEquals("Resolved", view.status());
        assertEquals("Resolved", row.getStatus());
        verify(notifier, times(1)).caseMoved(id, new CaseStatus.Resolved());
    }

    @Test
    void downstream503StillResolves() {
        CaseEntity row = row(new CaseStatus.InProgress());
        doThrow(new DownstreamUnavailable("downstream 503")).when(notifier).caseMoved(any(), any());

        CaseView view = service.resolve(id, "asiya");

        assertEquals("Resolved", view.status());
        assertEquals("Resolved", row.getStatus());
        verify(notifier, times(1)).caseMoved(id, new CaseStatus.Resolved());
    }

    @Test
    void rejectedStillResolves() {
        CaseEntity row = row(new CaseStatus.InProgress());
        doThrow(new DownstreamRejected("downstream 400")).when(notifier).caseMoved(any(), any());

        CaseView view = service.resolve(id, "asiya");

        assertEquals("Resolved", view.status());
        assertEquals("Resolved", row.getStatus());
        verify(notifier, times(1)).caseMoved(id, new CaseStatus.Resolved());
    }

    @Test
    void secondResolveDoesNotNotifyAgain() {
        row(new CaseStatus.Resolved());

        CaseView view = service.resolve(id, "asiya");

        assertEquals("Resolved", view.status());
        verifyNoInteractions(notifier);
    }
}
