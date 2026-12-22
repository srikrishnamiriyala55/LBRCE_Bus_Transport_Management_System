package com.web.sms.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RejectTransferRequest(
        @NotBlank(message = "A rejection reason is required")
        @Size(max = 500, message = "Rejection reason must not exceed 500 characters")
        String remarks) {}
