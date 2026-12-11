package com.example.bankcase.dto;

public record TokenResponse(String accessToken, String tokenType, long expiresIn) {
}
