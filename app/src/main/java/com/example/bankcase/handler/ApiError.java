package com.example.bankcase.handler;

public record ApiError(String code, String message, String correlationId) {
}
