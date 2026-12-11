package com.example.bankcase.dto;

import com.example.bankcase.domain.CaseView;

import java.util.UUID;

public record CaseResponse(UUID id, String businessKey, String status, String title) {

    public static CaseResponse from(CaseView view) {
        return new CaseResponse(view.id().value(), view.number().value(), view.status(), view.title());
    }
}
