package com.web.sms.service;

import com.web.sms.dto.response.*;
import com.web.sms.entity.Bus;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.jdbc.core.BeanPropertyRowMapper;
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
    private String year(){return "(:year is null or academic_year_id=:year)";}
    private DashboardResponse run(Map<String,String> expressions,Long year,Long bus){
        String sql="select "+expressions.entrySet().stream().map(e->e.getValue()+" as "+e.getKey()).collect(java.util.stream.Collectors.joining(","));
        DashboardResponse result=new DashboardResponse();jdbc.queryForMap(sql,new MapSqlParameterSource("year",year).addValue("bus",bus)).forEach(result::put);return result;
    }
    private long n(DashboardResponse r,String key){return ((Number)r.getData().get(key)).longValue();}
    public DashboardResponse admin(){
        Long year=reads.activeYearId();Map<String,String> q=new LinkedHashMap<>();
        q.put("totalStudents",count("student",""));q.put("totalBuses",count("bus",""));q.put("activeBuses",count("bus","status='ACTIVE'"));
        q.put("totalCapacity","(select coalesce(sum(total_seats),0) from bus where status='ACTIVE')");
        q.put("totalIncharges",count("incharge",""));q.put("activeIncharges",count("incharge","upper(status)='ACTIVE'"));q.put("inactiveIncharges",count("incharge","upper(status)='INACTIVE'"));
        q.put("historicalApplications",count("bus_application",""));q.put("historicalAllocations",count("transport_allocation",""));q.put("historicalFeeCollection",sum("paid_amount",""));
        q.put("studentsWithTransportation",count("transport_allocation","status='ACTIVE' and "+year()));
        q.put("totalFaculty",count("faculty_transport","status='ACTIVE' and academic_year_id=:year"));
        q.put("passesGenerated",count("bus_pass","status='ACTIVE' and "+year()));q.put("expiredOrRevokedPasses",count("bus_pass","status in ('EXPIRED','REVOKED','INACTIVE')"));
        for(String state:List.of("PENDING","APPROVED","REJECTED"))q.put(state.toLowerCase(Locale.ROOT)+"Applications",count("bus_application","status='"+state+"' and "+year()));
        q.put("totalExpectedFees",sum("total_amount",year()));q.put("totalFeeCollection",sum("paid_amount",year()));q.put("passEligibleStudents",count("fee","pass_eligible=true and "+year()));
        q.put("transferRequested",count("transfer_request","status='TRANSFER_REQUESTED' and "+year()));q.put("waitingNewIncharge",count("transfer_request","status='OLD_INCHARGE_APPROVED' and "+year()));
        q.put("completedTransfers",count("transfer_request","status='TRANSFER_COMPLETED' and "+year()));q.put("rejectedTransfers",count("transfer_request","status in ('OLD_INCHARGE_REJECTED','NEW_INCHARGE_REJECTED') and "+year()));
        q.put("renewalPending","""
          (select count(distinct old.student_id) from transport_allocation old where :year is not null and old.academic_year_id<>:year
           and not exists(select 1 from transport_allocation cur where cur.student_id=old.student_id and cur.academic_year_id=:year and cur.status='ACTIVE')
           and not exists(select 1 from bus_application a where a.student_id=old.student_id and a.academic_year_id=:year and a.status in ('PENDING','UNDER_REVIEW','APPROVED')))
          """);
        DashboardResponse r=run(q,year,null);long occupied=n(r,"studentsWithTransportation")+n(r,"totalFaculty");
        r.put("occupiedSeats",occupied);r.put("vacancy",Math.max(0,n(r,"totalCapacity")-occupied));r.put("inactiveBuses",n(r,"totalBuses")-n(r,"activeBuses"));
        r.put("studentsWithoutTransportation",Math.max(0,n(r,"totalStudents")-n(r,"studentsWithTransportation")));
        r.put("pendingFeeAmount",Math.max(0,n(r,"totalExpectedFees")-n(r,"totalFeeCollection")));
        r.put("fullBuses",reads.buses(year,true,null).stream().filter(b->b.getAvailableSeats()==0).count());
        r.put("activeAcademicYear",year==null?"—":jdbc.queryForObject("select year_name from academic_year where id=:year",Map.of("year",year),String.class));return r;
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
        DashboardResponse r=run(q,year,bus.getId());long occupied=n(r,"totalStudents")+n(r,"totalFaculty");
        r.put("busId",bus.getId());r.put("busNumber",bus.getBusNumber());r.put("startingPoint",bus.getStartingPoint());r.put("endingPoint",bus.getEndingPoint());r.put("busStatus",bus.getStatus());
        r.put("totalCapacity",bus.getTotalSeats());r.put("occupancy",occupied);r.put("vacancy",Math.max(0,bus.getTotalSeats()-occupied));r.put("remainingFee",Math.max(0,n(r,"requiredFee")-n(r,"collectedFee")));
        r.put("boardingPoints",reads.boardingPoints(bus.getId(),false));return r;
    }
}
