package com.web.sms.service;

import com.web.sms.dto.response.*;
import com.web.sms.entity.AcademicYear;
import com.web.sms.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Comparator;
import java.util.List;

@Service
public class StudentHistoryService {
    @org.springframework.beans.factory.annotation.Autowired private TransportReadService reads;
    @org.springframework.beans.factory.annotation.Autowired private org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate jdbc;
    @Transactional(readOnly=true)
    public List<StudentYearHistoryResponse> history(Long studentId){
        return bulkHistory(studentId,null);
    }
    @Transactional(readOnly=true)
    public List<StudentYearHistoryResponse> history(Long studentId,java.util.Set<Long> allowedAcademicYearIds){return bulkHistory(studentId,allowedAcademicYearIds);}
    @Transactional(readOnly=true)
    public List<StudentYearHistoryResponse> staffHistory(Long studentId, Long actor, java.util.Set<Long> allowedYears) {
        return bulkHistory(studentId, allowedYears, actor);
    }
    private <T> java.util.Map<String,List<T>> group(List<T> rows,java.util.function.Function<T,String> year){return rows.stream().collect(java.util.stream.Collectors.groupingBy(year));}
    private List<StudentYearHistoryResponse> bulkHistory(Long studentId,java.util.Set<Long> allowed){
        return bulkHistory(studentId, allowed, null);
    }
    private List<StudentYearHistoryResponse> bulkHistory(Long studentId,java.util.Set<Long> allowed,Long actor){
        if(allowed!=null&&allowed.isEmpty())return List.of();
        var params=new org.springframework.jdbc.core.namedparam.MapSqlParameterSource("student",studentId);
        String scope=allowed==null?"":" where y.id in (:allowed)";if(allowed!=null)params.addValue("allowed",allowed);
        var result=jdbc.query("select y.id academic_year_id,y.year_name academic_year,y.active,d.branch,d.study_year year,d.semester,d.status academic_status from academic_year y left join student_academic_details d on d.academic_year_id=y.id and d.student_id=:student"+scope+" order by y.start_date desc",params,org.springframework.jdbc.core.BeanPropertyRowMapper.newInstance(StudentYearHistoryResponse.class));
        // Each collection is fetched once, rather than once per academic year.
        var apps=group(reads.historyApplications(studentId,actor),ApplicationResponse::getAcademicYear);
        var alloc=group(reads.allocations(studentId,actor),AllocationHistoryResponse::getAcademicYear);
        var fee=group(reads.historyFees(studentId,actor),FeeResponse::getAcademicYear);
        var payment=group(reads.historyPayments(studentId,actor),PaymentResponse::getAcademicYear);
        var pass=group(reads.historyPasses(studentId,actor),PassResponse::getAcademicYear);
        var transfer=group(reads.historyTransfers(studentId,actor),TransferResponse::getAcademicYear);
        result.forEach(r->{String y=r.getAcademicYear();r.setApplications(apps.getOrDefault(y,List.of()));r.setAllocations(alloc.getOrDefault(y,List.of()));r.setFees(fee.getOrDefault(y,List.of()));r.setPayments(payment.getOrDefault(y,List.of()));r.setPasses(pass.getOrDefault(y,List.of()));r.setTransfers(transfer.getOrDefault(y,List.of()));});
        return result.stream().filter(this::hasHistory).toList();
    }
    private boolean hasHistory(StudentYearHistoryResponse r){return r.getBranch()!=null||!r.getApplications().isEmpty()||!r.getAllocations().isEmpty()||!r.getFees().isEmpty()||!r.getPayments().isEmpty()||!r.getPasses().isEmpty()||!r.getTransfers().isEmpty();}
}
