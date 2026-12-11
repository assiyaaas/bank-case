package com.example.bankcase.handler;

public record TokenResponse(String accessToken, String tokenType, long expiresIn) {
}
