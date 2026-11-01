package com.web.sms.dto.request;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
public record FacultyTransportRequest(
 @NotBlank @Pattern(regexp="[A-Za-z0-9_-]{1,100}") String employeeId,
 @NotBlank @Size(max=255) String name,
 @NotBlank @Pattern(regexp="CSE|AI&DS|IT|CSM|ECE|EEE|MECH|CIVIL|ASE|MBA") String department,
 @NotBlank @Size(max=100) String designation,
 @NotBlank @Email @Size(max=255) String email,
 @NotBlank @Pattern(regexp="[0-9]{10}") String phoneNumber,
 @NotBlank @Size(max=500) String address,
 @Pattern(regexp="[0-9]{10}|^$") String emergencyContact,
 @Pattern(regexp="MALE|FEMALE|OTHER|^$") String gender,
 @Past LocalDate dateOfBirth,
 @NotNull Long busId,@NotNull Long boardingPointId,
 @NotBlank @Pattern(regexp="ACTIVE|INACTIVE") String status) {}
