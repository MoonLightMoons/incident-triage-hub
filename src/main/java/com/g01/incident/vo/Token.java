package com.g01.incident.vo;

public record Token(String accessToken, String tokenType, long expiresInSeconds) {}
