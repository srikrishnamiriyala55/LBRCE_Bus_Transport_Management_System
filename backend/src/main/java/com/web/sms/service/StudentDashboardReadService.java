package com.web.sms.service;

import com.web.sms.dto.response.DashboardResponse;
import com.web.sms.exception.ResourceNotFoundException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.Map;

@Service
public class StudentDashboardReadService {
    private final NamedParameterJdbcTemplate jdbc;
    public StudentDashboardReadService(NamedParameterJdbcTemplate jdbc){this.jdbc=jdbc;}
    public DashboardResponse dashboard(Long student){
        var rows=jdbc.queryForList("""
          select s.name studentName,s.student_id rollNumber,s.status,
           y.id activeYearId,y.year_name academicYear,(d.id is not null) activeAcademicYearRegistered,
           (s.photo_data is null or octet_length(s.photo_data)=0) registrationPhotoRequired,
           a.id allocationId,b.bus_number busNumber,b.starting_point startingPoint,b.ending_point endingPoint,bp.station_name boardingPoint,
           i.name inchargeName,i.designation inchargeDesignation,i.department inchargeBranch,i.phone_number inchargePhoneNumber,
           (i.photo_data is not null and octet_length(i.photo_data)>0) inchargePhotoAvailable,
           exists(select 1 from bus_application app where app.student_id=s.id and app.academic_year_id=y.id and app.status in ('PENDING','UNDER_REVIEW')) hasActiveApplication,
           exists(select 1 from transfer_request tr where tr.student_id=s.id and tr.academic_year_id=y.id and tr.status in ('TRANSFER_REQUESTED','OLD_INCHARGE_APPROVED','NEW_INCHARGE_APPROVED')) hasActiveTransfer,
           (select count(*) from transfer_request tr where tr.student_id=s.id and tr.academic_year_id=y.id and tr.status<>'CANCELLED') usedTransfersCount,
           prev.id previousAllocationId,py.year_name previousAcademicYear,pb.bus_number previousBusNumber,pbp.station_name previousBoardingPoint,
           f.status feeStatus,f.total_amount totalFee,coalesce(f.paid_amount,0) paidAmount,
           case when f.total_amount>0 then coalesce(f.paid_amount,0)*100.0/f.total_amount else 0 end paidPercentage,
           coalesce(f.pass_eligible,false) passEligible,p.pass_number passNumber
          from student s left join academic_year y on y.id=(select id from academic_year where active=true order by id desc limit 1)
           left join student_academic_details d on d.student_id=s.id and d.academic_year_id=y.id
           left join transport_allocation a on a.student_id=s.id and a.academic_year_id=y.id and a.status='ACTIVE'
           left join bus b on b.id=a.bus_id left join incharge i on i.id=b.incharge_id left join boarding_points bp on bp.id=a.boarding_point_id
           left join fee f on f.allocation_id=a.id and f.student_id=s.id and f.academic_year_id=y.id
           left join bus_pass p on p.id=(select max(p2.id) from bus_pass p2 where p2.allocation_id=a.id and p2.status='ACTIVE')
           left join transport_allocation prev on prev.id=(select max(old.id) from transport_allocation old where old.student_id=s.id and old.academic_year_id<>y.id)
           left join academic_year py on py.id=prev.academic_year_id left join bus pb on pb.id=prev.bus_id left join boarding_points pbp on pbp.id=prev.boarding_point_id
          where s.id=:student
          """,Map.of("student",student));
        if(rows.isEmpty())throw new ResourceNotFoundException("Student not found");
        var data=rows.getFirst();boolean active=data.remove("activeYearId")!=null,allocated=data.remove("allocationId")!=null,previous=data.remove("previousAllocationId")!=null;
        long used=((Number)data.get("usedTransfersCount")).longValue();
        boolean app=flag(data.get("hasActiveApplication")),transfer=flag(data.get("hasActiveTransfer"));
        for(String key:new String[]{"hasActiveApplication","hasActiveTransfer","passEligible","activeAcademicYearRegistered","inchargePhotoAvailable","registrationPhotoRequired"})data.put(key,flag(data.get(key)));
        data.put("transportationStatus",!active?"NO_ACTIVE_ACADEMIC_YEAR":allocated?"ALLOCATED":"NOT_ALLOCATED");
        boolean activeStudent = "ACTIVE".equalsIgnoreCase((String) data.get("status"));
        data.put("previousYearAllocated",previous);data.put("needsRenewal",activeStudent&&active&&previous&&!allocated&&!app);
        boolean eligibleToApply=activeStudent&&active&&flag(data.get("activeAcademicYearRegistered"))
                &&!flag(data.get("registrationPhotoRequired"));
        data.put("canApply",eligibleToApply&&!allocated&&!app);data.put("canTransfer",activeStudent&&active&&allocated&&!transfer&&used<2);data.put("transferLimitReached",used>=2);
        data.put("passStatus",data.get("passNumber")==null?"INACTIVE":"ACTIVE");
        DashboardResponse r=new DashboardResponse();r.setData(data);return r;
    }
    private boolean flag(Object value){return Boolean.TRUE.equals(value)||(value instanceof Number n&&n.intValue()!=0);}
}
