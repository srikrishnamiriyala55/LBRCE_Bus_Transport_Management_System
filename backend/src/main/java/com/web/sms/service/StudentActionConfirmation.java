package com.web.sms.service;

import com.web.sms.exception.BadRequestException;

final class StudentActionConfirmation {
    private StudentActionConfirmation() {}

    static void require(String confirmation, String action, String rollNumber) {
        if (rollNumber == null || rollNumber.isBlank() || !(action + " " + rollNumber).equals(confirmation)) {
            throw new BadRequestException("Enter the exact confirmation phrase for this student's roll number.");
        }
    }
}
