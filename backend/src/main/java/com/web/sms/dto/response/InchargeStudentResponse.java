package com.web.sms.dto.response;
import com.web.sms.entity.*;

public class InchargeStudentResponse {
 public Long allocationId; public Long studentId; public String name; public String rollNumber; public String email; public String phoneNumber; public String dob; public String gender; public String address; public String branch; public Integer year; public Integer semester; public String bloodGroup; public String parentName; public String parentPhoneNumber;
 public String academicYear; public String boardingPoint; public String applicationStatus; public String transportationStatus="ACTIVE";
 public Long requiredFee=0L; public Long paidAmount=0L; public Long remainingFee=0L; public String feeStatus="PENDING";
 public String passStatus="INACTIVE";
 public static InchargeStudentResponse from(TransportAllocation a,Fee f,BusPass p){InchargeStudentResponse r=new InchargeStudentResponse();Student s=a.getStudent();r.allocationId=a.getId();r.studentId=s.getId();r.name=value(a.getStudentNameSnapshot(),s.getName());r.rollNumber=value(a.getRollNumberSnapshot(),s.getRollNumber());r.email=s.getEmail();r.phoneNumber=value(a.getPhoneNumberSnapshot(),s.getPhoneNumber());r.dob=s.getDob()==null?null:s.getDob().toString();r.gender=s.getGender();r.address=s.getAddress();r.branch=value(a.getBranchSnapshot(),s.getBranch());r.year=a.getStudyYearSnapshot()!=null?a.getStudyYearSnapshot():s.getYear();r.semester=a.getSemesterSnapshot()!=null?a.getSemesterSnapshot():s.getSemester();r.bloodGroup=s.getBloodGroup();r.parentName=s.getParentName();r.parentPhoneNumber=s.getParentPhoneNumber();r.academicYear=a.getAcademicYear()==null?null:a.getAcademicYear().getYearName();r.transportationStatus=a.getStatus()==null?null:a.getStatus().name();r.boardingPoint=value(a.getBoardingPointSnapshot(),a.getBoardingPoint().getStationName());r.applicationStatus=a.getApplication()!=null?a.getApplication().getStatus().name():"APPROVED";if(f!=null){r.requiredFee=f.getTotalAmount();r.paidAmount=f.getPaidAmount()==null?0:f.getPaidAmount();r.remainingFee=Math.max(0,r.requiredFee-r.paidAmount);r.feeStatus=f.getStatus();}if(p!=null)r.passStatus=p.getStatus().name();return r;}
 private static String value(String snapshot,String current){return snapshot==null||snapshot.isBlank()?current:snapshot;}
 public void setAllocationId(Long value){this.allocationId=value;}
 public void setStudentId(Long value){this.studentId=value;}
 public void setName(String value){this.name=value;}
 public void setRollNumber(String value){this.rollNumber=value;}
 public void setEmail(String value){this.email=value;}
 public void setPhoneNumber(String value){this.phoneNumber=value;}
 public void setDob(String value){this.dob=value;}
 public void setGender(String value){this.gender=value;}
 public void setAddress(String value){this.address=value;}
 public void setBranch(String value){this.branch=value;}
 public void setYear(Integer value){this.year=value;}
 public void setSemester(Integer value){this.semester=value;}
 public void setBloodGroup(String value){this.bloodGroup=value;}
 public void setParentName(String value){this.parentName=value;}
 public void setParentPhoneNumber(String value){this.parentPhoneNumber=value;}
 public void setAcademicYear(String value){this.academicYear=value;}
 public void setBoardingPoint(String value){this.boardingPoint=value;}
 public void setApplicationStatus(String value){this.applicationStatus=value;}
 public void setTransportationStatus(String value){this.transportationStatus=value;}
 public void setRequiredFee(Long value){this.requiredFee=value;}
 public void setPaidAmount(Long value){this.paidAmount=value;}
 public void setRemainingFee(Long value){this.remainingFee=value;}
 public void setFeeStatus(String value){this.feeStatus=value;}
 public void setPassStatus(String value){this.passStatus=value;}
}
