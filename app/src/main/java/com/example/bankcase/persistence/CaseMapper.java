package com.example.bankcase.persistence;

import com.example.bankcase.domain.CaseId;
import com.example.bankcase.domain.CaseNumber;
import com.example.bankcase.domain.CaseStatus;
import com.example.bankcase.domain.CaseView;

public final class CaseMapper {

    private CaseMapper() {
    }

    public static CaseEntity toEntity(CaseId id, CaseNumber number, CaseStatus status, String title) {
        var row = new CaseEntity();
        row.setId(id.value());
        row.setBusinessKey(number.value());
        row.setStatus(toText(status));
        row.setTitle(title);
        return row;
    }

    public static CaseView toView(CaseEntity row) {
        return new CaseView(
                new CaseId(row.getId()),
                new CaseNumber(row.getBusinessKey()),
                toText(fromText(row.getStatus())),
                row.getTitle());
    }

    public static String toText(CaseStatus status) {
        return switch (status) {
            case CaseStatus.New n -> "New";
            case CaseStatus.InProgress p -> "InProgress";
            case CaseStatus.Resolved r -> "Resolved";
        };
    }

    public static CaseStatus fromText(String text) {
        return switch (text) {
            case "New" -> new CaseStatus.New();
            case "InProgress" -> new CaseStatus.InProgress();
            case "Resolved" -> new CaseStatus.Resolved();
            default -> throw new IllegalStateException("Unknown status in database: " + text);
        };
    }
}
