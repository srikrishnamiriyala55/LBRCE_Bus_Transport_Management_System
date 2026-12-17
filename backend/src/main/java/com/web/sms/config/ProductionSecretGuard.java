package com.web.sms.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public class ProductionSecretGuard {
    public ProductionSecretGuard(Environment env, @Value("${jwt.secret}") String jwt,
                                 @Value("${otp.hash-secret}") String otp) {
        if (!"true".equalsIgnoreCase(env.getProperty("RENDER")) && !env.matchesProfiles("prod", "production")) return;
        if (jwt.startsWith("local-dev-only-") || otp.startsWith("local-development-") || otp.length() < 32 || jwt.equals(otp)) {
            throw new IllegalStateException("Production requires private, separate JWT_SECRET and OTP_HASH_SECRET values");
        }
    }
}
