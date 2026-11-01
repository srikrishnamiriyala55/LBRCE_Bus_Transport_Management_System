package com.web.sms.entity;

import jakarta.persistence.*;

@Entity
@Table(name="faculty_transport", uniqueConstraints=@UniqueConstraint(columnNames={"employee_id","academic_year_id"}))
public class FacultyTransport {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    private String employeeId;
    private String name;
    private String department;
    private String designation;
    private String email;
    private String phoneNumber;
    private String address;
    private String emergencyContact;
    private String gender;
    private java.time.LocalDate dateOfBirth;
    private Long busId;
    private Long boardingPointId;
    private Long academicYearId;
    private String busNumber;
    private String boardingPoint;
    private String status;
    private String createdBy;
    private java.time.LocalDateTime createdAt;
    private java.time.LocalDateTime updatedAt;
    public Long getId(){return id;}
    public void setId(Long value){id=value;}
    public String getEmployeeId(){return employeeId;}
    public void setEmployeeId(String value){employeeId=value;}
    public String getName(){return name;}
    public void setName(String value){name=value;}
    public String getDepartment(){return department;}
    public void setDepartment(String value){department=value;}
    public String getDesignation(){return designation;}
    public void setDesignation(String value){designation=value;}
    public String getEmail(){return email;}
    public void setEmail(String value){email=value;}
    public String getPhoneNumber(){return phoneNumber;}
    public void setPhoneNumber(String value){phoneNumber=value;}
    public String getAddress(){return address;}
    public void setAddress(String value){address=value;}
    public String getEmergencyContact(){return emergencyContact;}
    public void setEmergencyContact(String value){emergencyContact=value;}
    public String getGender(){return gender;}
    public void setGender(String value){gender=value;}
    public java.time.LocalDate getDateOfBirth(){return dateOfBirth;}
    public void setDateOfBirth(java.time.LocalDate value){dateOfBirth=value;}
    public Long getBusId(){return busId;}
    public void setBusId(Long value){busId=value;}
    public Long getBoardingPointId(){return boardingPointId;}
    public void setBoardingPointId(Long value){boardingPointId=value;}
    public Long getAcademicYearId(){return academicYearId;}
    public void setAcademicYearId(Long value){academicYearId=value;}
    public String getBusNumber(){return busNumber;}
    public void setBusNumber(String value){busNumber=value;}
    public String getBoardingPoint(){return boardingPoint;}
    public void setBoardingPoint(String value){boardingPoint=value;}
    public String getStatus(){return status;}
    public void setStatus(String value){status=value;}
    public String getCreatedBy(){return createdBy;}
    public void setCreatedBy(String value){createdBy=value;}
    public java.time.LocalDateTime getCreatedAt(){return createdAt;}
    public void setCreatedAt(java.time.LocalDateTime value){createdAt=value;}
    public java.time.LocalDateTime getUpdatedAt(){return updatedAt;}
    public void setUpdatedAt(java.time.LocalDateTime value){updatedAt=value;}
}

