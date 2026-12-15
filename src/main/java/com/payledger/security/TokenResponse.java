package com.payledger.security;

public record TokenResponse(String accessToken, String tokenType, long expiresInSeconds) {
}