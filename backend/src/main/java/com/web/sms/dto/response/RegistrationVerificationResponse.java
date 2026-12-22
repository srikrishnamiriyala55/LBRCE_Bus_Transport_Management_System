package com.web.sms.dto.response;

public record RegistrationVerificationResponse(String verificationToken, long expiresInSeconds) {}
