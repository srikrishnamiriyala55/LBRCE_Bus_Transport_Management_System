package com.web.sms.service;

import com.web.sms.dto.response.*;
import com.web.sms.entity.Bus;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

/** Database-side aggregates: a bounded number of round trips regardless of enrolment. */
@Service
@Transactional(readOnly=true)
public class DashboardReadService {
    private final NamedParameterJdbcTemplate jdbc;
    private final TransportReadService reads;
    public DashboardReadService(NamedParameterJdbcTemplate jdbc,TransportReadService reads){this.jdbc=jdbc;this.reads=reads;}
    private String count(String table,String predicate){return "(select count(*) from "+table+(predicate.isEmpty()?"":" where "+predicate)+")";}
    private String sum(String field,String predicate){return "(select coalesce(sum("+field+"),0) from fee"+(predicate.isEmpty()?"":" where "+predicate)+")";}
    private DashboardResponse run(String prefix, Map<String,String> expressions, MapSqlParameterSource parameters){
        String sql=prefix+"select "+expressions.entrySet().stream().map(e->e.getValue()+" as "+e.getKey()).collect(java.util.stream.Collectors.joining(","));
        DashboardResponse result=new DashboardResponse();jdbc.queryForMap(sql,parameters).forEach(result::put);return result;
    }
    private long n(DashboardResponse r,String key){return ((Number)r.getData().get(key)).longValue();}
    public DashboardResponse admin(){
        String year = "(select id from current_year)";
        String inYear = "(" + year + " is null or academic_year_id=" + year + ")";
        Map<String,String> q=new LinkedHashMap<>();
        q.put("totalStudents",count("student",""));q.put("totalBuses",count("bus",""));q.put("activeBuses",count("bus","status='ACTIVE'"));
        q.put("totalCapacity","(select coalesce(sum(total_seats),0) from bus where status='ACTIVE')");
        q.put("totalIncharges",count("incharge",""));q.put("activeIncharges",count("incharge","upper(status)='ACTIVE'"));q.put("inactiveIncharges",count("incharge","upper(status)='INACTIVE'"));
        q.put("historicalApplications",count("bus_application",""));q.put("historicalAllocations",count("transport_allocation",""));q.put("historicalFeeCollection",sum("paid_amount",""));
        q.put("studentsWithTransportation","(select coalesce(sum(occupied),0) from student_occupancy)");
        q.put("totalFaculty","(select coalesce(sum(occupied),0) from faculty_occupancy)");
        q.put("passesGenerated",count("bus_pass","status='ACTIVE' and "+inYear));q.put("expiredOrRevokedPasses",count("bus_pass","status in ('EXPIRED','REVOKED','INACTIVE')"));
        for(String state:List.of("PENDING","APPROVED","REJECTED"))q.put(state.toLowerCase(Locale.ROOT)+"Applications",count("bus_application","status='"+state+"' and "+inYear));
        q.put("totalExpectedFees",sum("total_amount",inYear));q.put("totalFeeCollection",sum("paid_amount",inYear));q.put("passEligibleStudents",count("fee","pass_eligible=true and "+inYear));
        q.put("transferRequested",count("transfer_request","status='TRANSFER_REQUESTED' and "+inYear));q.put("waitingNewIncharge",count("transfer_request","status='OLD_INCHARGE_APPROVED' and "+inYear));
        q.put("completedTransfers",count("transfer_request","status='TRANSFER_COMPLETED' and "+inYear));q.put("rejectedTransfers",count("transfer_request","status in ('OLD_INCHARGE_REJECTED','NEW_INCHARGE_REJECTED','ADMIN_REJECTED') and "+inYear));
        q.put("renewalPending","""
          (select count(distinct old.student_id) from current_year y
           join transport_allocation old on old.academic_year_id<>y.id
           where not exists(select 1 from transport_allocation cur where cur.student_id=old.student_id and cur.academic_year_id=y.id and cur.status='ACTIVE')
           and not exists(select 1 from bus_application a where a.student_id=old.student_id and a.academic_year_id=y.id and a.status in ('PENDING','UNDER_REVIEW','APPROVED')))
          """);
        q.put("fullBuses","""
          (select count(*) from bus b
           left join student_occupancy s on s.bus_id=b.id and exists(select 1 from current_year)
           left join faculty_occupancy f on f.bus_id=b.id
           where b.status='ACTIVE' and coalesce(s.occupied,0)+coalesce(f.occupied,0)>=coalesce(b.total_seats,0))
          """);
        q.put("activeAcademicYear","coalesce((select year_name from current_year),'—')");
        DashboardResponse r=run("""
                with current_year as (
                    select id,year_name from academic_year where active=true order by id desc limit 1
                ), student_occupancy as (
                    select bus_id,count(*) occupied from transport_allocation
                    where status='ACTIVE' and %s group by bus_id
                ), faculty_occupancy as (
                    select bus_id,count(*) occupied from faculty_transport
                    where status='ACTIVE' and academic_year_id=%s group by bus_id
                )
                """.formatted(inYear, year),q,new MapSqlParameterSource());
        long occupied=n(r,"studentsWithTransportation")+n(r,"totalFaculty");
        r.put("occupiedSeats",occupied);r.put("vacancy",Math.max(0,n(r,"totalCapacity")-occupied));r.put("inactiveBuses",n(r,"totalBuses")-n(r,"activeBuses"));
        r.put("studentsWithoutTransportation",Math.max(0,n(r,"totalStudents")-n(r,"studentsWithTransportation")));
        r.put("pendingFeeAmount",Math.max(0,n(r,"totalExpectedFees")-n(r,"totalFeeCollection")));
        return r;
    }
    public DashboardResponse incharge(Bus bus){
        Long year=reads.activeYearId();String scope="bus_id=:bus and academic_year_id=:year";Map<String,String> q=new LinkedHashMap<>();
        q.put("totalStudents",count("transport_allocation",scope+" and status='ACTIVE'"));q.put("totalFaculty",count("faculty_transport",scope+" and status='ACTIVE'"));
        q.put("approvedStudents",count("bus_application",scope+" and status='APPROVED'"));q.put("pendingApplications",count("bus_application",scope+" and status='PENDING'"));q.put("rejectedApplications",count("bus_application",scope+" and status='REJECTED'"));
        q.put("pendingTransferReleases",count("transfer_request","current_bus_id=:bus and academic_year_id=:year and status='TRANSFER_REQUESTED'"));
        q.put("pendingTransferAcceptances",count("transfer_request","requested_bus_id=:bus and academic_year_id=:year and status='OLD_INCHARGE_APPROVED'"));
        String feeScope="academic_year_id=:year and allocation_id in (select id from transport_allocation where bus_id=:bus and status='ACTIVE')";
        q.put("requiredFee",sum("total_amount",feeScope));q.put("collectedFee",sum("paid_amount",feeScope));
        q.put("activePasses",count("bus_pass","academic_year_id=:year and status='ACTIVE' and allocation_id in (select id from transport_allocation where bus_id=:bus and status='ACTIVE')"));
        DashboardResponse r=run("",q,new MapSqlParameterSource("year",year).addValue("bus",bus.getId()));
        long occupied=n(r,"totalStudents")+n(r,"totalFaculty");
        r.put("busId",bus.getId());r.put("busNumber",bus.getBusNumber());r.put("startingPoint",bus.getStartingPoint());r.put("endingPoint",bus.getEndingPoint());r.put("busStatus",bus.getStatus());
        r.put("totalCapacity",bus.getTotalSeats());r.put("occupancy",occupied);r.put("vacancy",Math.max(0,bus.getTotalSeats()-occupied));r.put("remainingFee",Math.max(0,n(r,"requiredFee")-n(r,"collectedFee")));
        r.put("boardingPoints",reads.boardingPoints(bus.getId(),false));return r;
    }
}
