package com.example.bankcase.dto;

public record ApiError(String code, String message, String correlationId) {
}
