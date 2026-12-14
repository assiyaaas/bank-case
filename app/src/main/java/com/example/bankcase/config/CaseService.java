package com.example.bankcase.config;

import com.example.bankcase.domain.CaseId;
import com.example.bankcase.domain.CaseNotifier;
import com.example.bankcase.domain.CaseNumber;
import com.example.bankcase.domain.CaseStatus;
import com.example.bankcase.domain.CaseView;
import com.example.bankcase.domain.DownstreamRejected;
import com.example.bankcase.domain.DownstreamUnavailable;
import com.example.bankcase.domain.DuplicateCase;
import com.example.bankcase.domain.MissingCase;
import com.example.bankcase.domain.Rule;
import com.example.bankcase.persistence.CaseJpa;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

import static com.example.bankcase.persistence.CaseMapper.fromText;
import static com.example.bankcase.persistence.CaseMapper.toEntity;
import static com.example.bankcase.persistence.CaseMapper.toText;
import static com.example.bankcase.persistence.CaseMapper.toView;

@Service
public class CaseService {

    private static final Logger log = LoggerFactory.getLogger(CaseService.class);

    private final Rule rules;
    private final CaseNotifier notifier;
    private final CaseJpa cases;

    public CaseService(Rule rules, CaseNotifier notifier, CaseJpa cases) {
        this.rules = rules;
        this.notifier = notifier;
        this.cases = cases;
    }

    public CaseStatus move(CaseId id, CaseStatus from, CaseStatus to) {
        rules.check(from, to);
        notifySafely(id, to);
        return to;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CaseView register(CaseId id, CaseNumber number, String title) {
        var row = toEntity(id, number, new CaseStatus.New(), title);
        try {
            cases.insert(row);
            cases.flush();
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateCase(number);
        }
        return toView(row);
    }

    @Transactional(readOnly = true)
    public CaseView require(CaseId id) {
        return cases.find(id.value())
                .map(row -> toView(row))
                .orElseThrow(() -> new MissingCase(id));
    }

    @Transactional(readOnly = true)
    public List<CaseView> list() {
        return cases.all().stream()
                .map(row -> toView(row))
                .toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CaseView take(CaseId id, String actor) {
        return transition(id, new CaseStatus.InProgress(), actor);
    }

    @PreAuthorize("hasRole('SUPERVISOR')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CaseView resolve(CaseId id, String actor) {
        return transition(id, new CaseStatus.Resolved(), actor);
    }

    private CaseView transition(CaseId id, CaseStatus to, String actor) {
        var row = cases.find(id.value()).orElseThrow(() -> new MissingCase(id));
        CaseStatus from = fromText(row.getStatus());
        if (from.equals(to)) {
            return toView(row);
        }
        rules.check(from, to);
        row.setStatus(toText(to));
        cases.flush();
        log.info("case {} moved from {} to {} by {}", id.value(), from, to, actor);
        afterCommit(() -> notifySafely(id, to));
        return toView(row);
    }

    private void notifySafely(CaseId id, CaseStatus to) {
        try {
            notifier.caseMoved(id, to);
        } catch (DownstreamUnavailable | DownstreamRejected e) {
            log.info("case {} notification failed: {}", id.value(), e.getMessage());
        }
    }

    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void insertTwice(CaseNumber number) {
        cases.insert(toEntity(CaseId.newId(), number, new CaseStatus.New(), "Card blocked"));
        try {
            cases.insert(toEntity(CaseId.newId(), number, new CaseStatus.New(), "Card blocked again"));
            cases.flush();
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateCase(number);
        }
    }
}
