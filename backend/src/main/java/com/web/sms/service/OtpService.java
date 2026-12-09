package com.web.sms.service;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.web.sms.entity.OtpChallenge;
import com.web.sms.exception.BadRequestException;
import com.web.sms.exception.ServiceUnavailableException;
import com.web.sms.exception.TooManyRequestsException;
import com.web.sms.repository.OtpChallengeRepository;

@Service
public class OtpService {
    private static final Logger LOGGER = LoggerFactory.getLogger(OtpService.class);
    public static final String REGISTRATION = "REGISTRATION";
    private static final int EXPIRY_MINUTES = 5;
    private static final int MAX_SENDS_PER_WINDOW = 5;
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final OtpChallengeRepository repository;
    private final TransactionalEmailService emailService;
    private final OfficialBrandingService brandingService;
    private final boolean enabled; 
    private final String hashSecret;
    private org.springframework.transaction.support.TransactionTemplate transactions;
    @org.springframework.beans.factory.annotation.Autowired
    void configureTransactions(org.springframework.transaction.PlatformTransactionManager manager){
        transactions=new org.springframework.transaction.support.TransactionTemplate(manager);
        transactions.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }
    private <T>T shortTransaction(java.util.function.Supplier<T> operation){return transactions==null?operation.get():transactions.execute(status->operation.get());}
    private record Prepared(OtpChallenge challenge,String otp,String email,String purpose){}

    public OtpService(OtpChallengeRepository repository,
                      TransactionalEmailService emailService,
                      OfficialBrandingService brandingService,
                      @Value("${otp.enabled:false}") boolean enabled,
                      @Value("${otp.hash-secret:}") String hashSecret) {
        this.repository = repository;
        this.emailService = emailService;
        this.brandingService = brandingService;
        this.enabled = enabled;
        this.hashSecret = hashSecret;
    }

    public void send(String email, String purpose) {
        Prepared prepared=shortTransaction(()->prepare(email,purpose));
        String messageId;
        try { messageId=sendEmail(prepared.email(),prepared.otp(),prepared.purpose()); }
        catch(ServiceUnavailableException failure){finishDelivery(prepared,"FAILED",null);throw failure;}
        finishDelivery(prepared,"SENT",messageId);
    }

    private Prepared prepare(String email,String purpose){
        requireConfigured();
        String normalizedEmail = normalize(email);
        String normalizedPurpose = normalizePurpose(purpose);
        LocalDateTime now = LocalDateTime.now();
        OtpChallenge challenge = repository.findForUpdate(normalizedEmail, normalizedPurpose).orElseGet(OtpChallenge::new);

        if (challenge.getId() != null && challenge.getLastSentAt() != null
                && challenge.getLastSentAt().plusSeconds(30).isAfter(now)) {
            throw new TooManyRequestsException("Please wait 30 seconds before requesting another OTP");
        }
        boolean newWindow = challenge.getWindowStartedAt() == null || challenge.getWindowStartedAt().plusMinutes(15).isBefore(now);
        int nextCount = newWindow ? 1 : challenge.getSendCount() + 1;
        if (!newWindow && nextCount > MAX_SENDS_PER_WINDOW) {
            throw new TooManyRequestsException("OTP request limit reached. Try again after 15 minutes.");
        }

        String otp = "%06d".formatted(RANDOM.nextInt(1_000_000));
        byte[] saltBytes = new byte[16];
        RANDOM.nextBytes(saltBytes);
        String salt = HexFormat.of().formatHex(saltBytes);
        challenge.setEmail(normalizedEmail);
        challenge.setPurpose(normalizedPurpose);
        challenge.setSalt(salt);
        challenge.setOtpHash(hash(normalizedEmail, normalizedPurpose, otp, salt));
        challenge.setExpiresAt(now.plusMinutes(EXPIRY_MINUTES));
        challenge.setLastSentAt(now);
        challenge.setWindowStartedAt(newWindow ? now : challenge.getWindowStartedAt());
        challenge.setSendCount(nextCount);
        challenge.setFailedAttempts(0);
        challenge.setConsumedAt(null);
        challenge.setProviderMessageId(null);
        challenge.setDeliveryStatus("PENDING");
        challenge.setUpdatedAt(now);
        repository.saveAndFlush(challenge);
        return new Prepared(challenge,otp,normalizedEmail,normalizedPurpose);
    }

    private void finishDelivery(Prepared prepared,String status,String providerId){
        shortTransaction(()->{
            OtpChallenge latest=transactions==null?prepared.challenge():repository.findForUpdate(prepared.email(),prepared.purpose()).orElseThrow();
            // A delayed provider response must never overwrite a newer challenge.
            if(latest.getSalt().equals(prepared.challenge().getSalt())){
                latest.setDeliveryStatus(status);
                latest.setProviderMessageId(providerId);
                if ("SENT".equals(status)) {
                    latest.setExpiresAt(LocalDateTime.now().plusMinutes(EXPIRY_MINUTES));
                }
                repository.save(latest);
            }
            return null;
        });
    }

    @Transactional(noRollbackFor = BadRequestException.class)
    public void verify(String email, String purpose, String otp) {
        requireConfigured();
        String normalizedEmail = normalize(email);
        String normalizedPurpose = normalizePurpose(purpose);
        if (otp == null || !otp.matches("^[0-9]{6}$")) throw new BadRequestException("OTP must contain 6 digits");
        OtpChallenge challenge = repository.findForUpdate(normalizedEmail, normalizedPurpose)
                .orElseThrow(() -> new BadRequestException("No OTP request was found. Request a new OTP."));
        if(!"SENT".equals(challenge.getDeliveryStatus()))throw new BadRequestException("OTP delivery is not complete. Request a new OTP if delivery failed.");
        LocalDateTime now = LocalDateTime.now();
        if (challenge.getConsumedAt() != null) throw new BadRequestException("This OTP has already been used. Request a new OTP.");
        if (challenge.getExpiresAt().isBefore(now)) throw new BadRequestException("OTP expired. Request a new OTP.");
        if (challenge.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) throw new BadRequestException("Too many incorrect attempts. Request a new OTP.");

        byte[] expected = challenge.getOtpHash().getBytes(StandardCharsets.US_ASCII);
        byte[] supplied = hash(normalizedEmail, normalizedPurpose, otp, challenge.getSalt()).getBytes(StandardCharsets.US_ASCII);
        if (!MessageDigest.isEqual(expected, supplied)) {
            challenge.setFailedAttempts(challenge.getFailedAttempts() + 1);
            repository.save(challenge);
            throw new BadRequestException(challenge.getFailedAttempts() >= MAX_FAILED_ATTEMPTS
                    ? "Too many incorrect attempts. Request a new OTP." : "Invalid OTP");
        }
        challenge.setConsumedAt(now);
        repository.save(challenge);
    }

    private String sendEmail(String recipient, String otp, String purpose) {
        try {
            String verificationType = REGISTRATION.equals(purpose) ? "student registration" : "login";
            return emailService.sendHtml(recipient, "Your LBRCE BUS verification code", """
                    <!doctype html><html><body style="font-family:Arial,sans-serif;background:#f3f4f6;padding:24px">
                    <div style="max-width:560px;margin:auto;background:white;border-radius:12px;overflow:hidden;border:1px solid #e5e7eb">
                      %s
                      <div style="padding:24px;text-align:center"><p>Use this code to complete your %s verification:</p><div style="font-size:32px;letter-spacing:8px;font-weight:bold;color:#1e3a8a;margin:22px">%s</div><p>This OTP is valid for <strong>5 minutes</strong> and can be used only once.</p><p style="font-size:12px;color:#6b7280">If you did not request this code, do not share it with anyone.</p></div>
                      %s
                    </div></body></html>
                    """.formatted(brandingService.emailHeader("Email Verification"), verificationType, otp,
                            brandingService.emailFooter()));
        } catch (ServiceUnavailableException exception) {
            throw exception;
        } catch (Exception exception) {
            LOGGER.error("OTP email delivery failed for recipient domain {}: {}",
                    recipient.substring(recipient.lastIndexOf('@') + 1), exception.getMessage(), exception);
            throw new ServiceUnavailableException("Unable to send the OTP email. Please try again shortly.", exception);
        }
    }

    private String hash(String email, String purpose, String otp, String salt) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hashSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((salt + "|" + email + "|" + purpose + "|" + otp).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException | InvalidKeyException exception) {
            throw new IllegalStateException("Unable to secure OTP", exception);
        }
    }

    private void requireConfigured() {
        if (!enabled) throw new ServiceUnavailableException("Email OTP is not enabled. Contact the transport administrator.", null);
        if (!StringUtils.hasText(hashSecret) || hashSecret.length() < 32) {
            throw new ServiceUnavailableException("OTP security configuration is incomplete. Contact the transport administrator.", null);
        }
    }
    private String normalize(String email) {
        if (email == null || email.isBlank()) throw new BadRequestException("Email is required");
        return email.trim().toLowerCase();
    }
    private String normalizePurpose(String purpose) {
        if (!(purpose != null && purpose.startsWith("LOGIN_") && purpose.length() == 30) && !REGISTRATION.equals(purpose)) throw new IllegalArgumentException("Invalid OTP purpose");
        return purpose;
    }

    public static String loginPurpose(String loginId) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(loginId.trim().toUpperCase().getBytes(StandardCharsets.UTF_8));
            return "LOGIN_" + HexFormat.of().formatHex(digest).substring(0, 24);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Unable to create OTP login context", exception);
        }
    }
}
