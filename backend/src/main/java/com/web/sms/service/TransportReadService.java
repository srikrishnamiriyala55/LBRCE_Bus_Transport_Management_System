package com.web.sms.service;

import com.web.sms.dto.response.*;
import org.springframework.jdbc.core.BeanPropertyRowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.*;

/** Scalar read models deliberately exclude passwords, photo bytes and ORM graphs.
 * Authorization scopes are supplied by the authenticated controller, never by the browser.
 * All matching records remain available; query count does not grow with row count.
 */
@Service
public class TransportReadService {
    private final NamedParameterJdbcTemplate jdbc;
    public TransportReadService(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }

    public static final int CHUNK_SIZE = 250;

    private String chunkClause(Long offset) {
        if (offset == null) return "";
        if (offset < 0) throw new com.web.sms.exception.BadRequestException("Invalid record offset");
        return " limit " + (CHUNK_SIZE + 1) + " offset :chunkOffset";
    }

    public List<StudentProfileResponse> studentChunk(String search, String branch, Long year, Integer studyYear, Long offset) {
        return studentProfiles(search, branch, year, null, studyYear, offset);
    }

    public List<ApplicationResponse> applicationChunk(Long year, Long bus, String status, String search,
            String branch, Integer studyYear, Long actor, Long offset) {
        return applicationRows(year, bus, null, status, search, branch, studyYear, actor, offset);
    }

    public List<InchargeStudentResponse> staffStudentChunk(Long actor, Long year, String search, String branch,
            Integer studyYear, Long point, String payment, String pass, Long offset) {
        return studentRows(null, year, search, branch, studyYear, point, payment, pass, actor, offset);
    }

    private <T> List<T> list(String sql, MapSqlParameterSource p, Class<T> type) {
        return jdbc.query(sql, p, BeanPropertyRowMapper.newInstance(type));
    }
    private MapSqlParameterSource scope(Long year, Long bus, Long student) {
        return new MapSqlParameterSource("year",year).addValue("bus",bus).addValue("student",student);
    }
    private String term(String search) { return search == null || search.isBlank() ? null : "%"+search.trim().toLowerCase(Locale.ROOT)+"%"; }
    private MapSqlParameterSource academicFilters(MapSqlParameterSource params, String branch, Integer studyYear) {
        return params.addValue("branch", branch == null || branch.isBlank() ? null : branch.trim().toLowerCase(Locale.ROOT))
                .addValue("studyYear", studyYear);
    }

    public Long activeYearId() {
        return jdbc.query("select id from academic_year where active=true order by id desc limit 1",Map.of(),(rs,n)->rs.getLong(1)).stream().findFirst().orElse(null);
    }
    public List<BoardingPointResponse> boardingPoints(Long bus,boolean activeOnly){
        return list("select p.id,p.station_name,p.fee_amount,p.order_index,p.status,p.bus_id,b.bus_number from boarding_points p join bus b on b.id=p.bus_id where (:bus is null or p.bus_id=:bus) and (:activeOnly=false or p.status='ACTIVE') order by b.bus_number,p.order_index,p.station_name",
            new MapSqlParameterSource("bus",bus).addValue("activeOnly",activeOnly),BoardingPointResponse.class);
    }
    public List<Map<String,Object>> inchargeDirectory() {
        return jdbc.queryForList("""
                select id, teacher_id teacherId, name, email, phone_number phoneNumber, address,
                       department, designation, status, photo_content_type photoContentType,
                       created_at createdAt, updated_at updatedAt
                from incharge order by id
                """, Map.of());
    }

    public Map<String,Object> inchargeProfile(Long inchargeId) {
        return jdbc.queryForMap("""
                select i.teacher_id teacherId, i.name, i.email, i.phone_number phoneNumber, i.address,
                       i.department, i.designation,
                       case when octet_length(i.photo_data) > 0 then true else false end photoAvailable,
                       (select b.bus_number from bus b where b.incharge_id = i.id order by b.id limit 1) assignedBus
                from incharge i where i.id = :id
                """, Map.of("id", inchargeId));
    }

    public Set<Long> facultyBusScope(Long incharge, Long year, boolean active) {
        String sql = active
                ? "select id from bus where incharge_id = :incharge"
                : "select distinct bus_id from bus_incharge_assignment where incharge_id = :incharge and academic_year_id = :year";
        return new HashSet<>(jdbc.query(sql, Map.of("incharge", incharge, "year", year), (rs, n) -> rs.getLong(1)));
    }

    public List<BoardingPointResponse> boardingPointsForBuses(Set<Long> busIds) {
        if (busIds == null) return boardingPoints(null, false);
        if (busIds.isEmpty()) return List.of();
        return list("""
                select p.id,p.station_name,p.fee_amount,p.order_index,p.status,p.bus_id,b.bus_number
                from boarding_points p join bus b on b.id=p.bus_id
                where p.bus_id in (:ids) order by b.bus_number,p.order_index,p.station_name
                """, new MapSqlParameterSource("ids", busIds), BoardingPointResponse.class);
    }

    private static String managed(String bus, String year, String at) {
        return """
                exists(select 1 from bus_incharge_assignment h
                    join bus scoped_bus on scoped_bus.id=h.bus_id
                    join academic_year scoped_year on scoped_year.id=h.academic_year_id
                    where h.incharge_id=:incharge and h.bus_id=%s and h.academic_year_id=%s
                      and ((scoped_year.active=true and scoped_bus.incharge_id=h.incharge_id
                            and h.status='ACTIVE' and h.ended_at is null)
                         or (scoped_year.active=false
                            and (%s>=h.assigned_at or h.assigned_by in ('MIGRATION','ROLLOVER_BACKFILL'))
                            and (h.ended_at is null or %s<=h.ended_at))))
                """.formatted(bus, year, at, at);
    }

    public Set<Long> allowedHistoryYears(Long student, Long incharge) {
        return new HashSet<>(jdbc.query("select distinct a.academic_year_id from transport_allocation a where a.student_id=:student and "
                + managed("a.bus_id","a.academic_year_id","a.allocated_at"),
                Map.of("student",student,"incharge",incharge),(rs,n)->rs.getLong(1)));
    }

    public boolean canViewPass(Long pass, Long incharge) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from bus_pass p join transport_allocation a on a.id=p.allocation_id where p.id=:id and "
                + managed("a.bus_id","p.academic_year_id","coalesce(p.generated_at,p.created_at)") + ")",
                Map.of("id",pass,"incharge",incharge),Boolean.class));
    }

    public boolean canViewApplication(Long application, Long incharge) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from bus_application a where a.id=:id and "
                + managed("a.bus_id","a.academic_year_id","a.applied_at") + ")",
                Map.of("id",application,"incharge",incharge),Boolean.class));
    }

    public boolean canManageFee(Long fee, Long incharge) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from fee f join transport_allocation a on a.id=f.allocation_id
                where f.id=:id and
                """ + managed("a.bus_id","f.academic_year_id","a.allocated_at") + ")",
                Map.of("id",fee,"incharge",incharge),Boolean.class));
    }

    List<ApplicationResponse> historyApplications(Long student, Long actor) {
        return applicationRows(null,null,student,null,null,null,null,actor);
    }

    List<FeeResponse> historyFees(Long student, Long actor) {
        return feeRows(null,null,student,null,actor,null,null);
    }

    List<PassResponse> historyPasses(Long student, Long actor) {
        return passRows(null,null,student,null,actor,null,null);
    }

    List<TransferResponse> historyTransfers(Long student, Long actor) {
        return transferRows(null,null,student,null,null,null,actor);
    }

    List<PaymentResponse> historyPayments(Long student, Long actor) {
        return paymentRows(null,null,student,null,null,null,null,null,actor,null,null);
    }
    public List<StudentProfileResponse> students(String search,String branch,Long year) {
        return students(search,branch,year,null);
    }

    public List<StudentProfileResponse> students(String search, String branch, Long year, Integer studyYear) {
        return studentProfiles(search,branch,year,null,studyYear);
    }
    public StudentProfileResponse profile(Long student){
        return studentProfiles(null,null,activeYearId(),student,null).stream().findFirst().orElseThrow(()->new com.web.sms.exception.ResourceNotFoundException("Student not found"));
    }
    private List<StudentProfileResponse> studentProfiles(String search,String branch,Long year,Long student,Integer studyYear) {
        return studentProfiles(search, branch, year, student, studyYear, null);
    }

    private List<StudentProfileResponse> studentProfiles(String search,String branch,Long year,Long student,Integer studyYear, Long offset) {
        return list("""
          select s.id,s.student_id roll_number,s.name,s.email,s.phone_number,s.dob,s.gender,s.address,
           case when :year is null then s.branch else coalesce(d.branch,s.branch) end branch,
           case when :year is null then s.year else coalesce(d.study_year,s.year) end year,
           case when :year is null then s.semester else coalesce(d.semester,s.semester) end semester,
           s.blood_group,s.status,s.parent_name,s.parent_phone_number,
           (s.photo_data is not null and octet_length(s.photo_data)>0) photo_available
          from student s left join student_academic_details d on d.student_id=s.id and d.academic_year_id=:year
          where (:year is null or d.id is not null or :student is not null) and (:student is null or s.id=:student)
           and (:branch is null or lower(coalesce(d.branch,s.branch))=:branch)
           and (:studyYear is null or coalesce(d.study_year,s.year)=:studyYear)
           and (:search is null or lower(concat_ws(' ',s.student_id,s.name,s.email,s.phone_number,s.address,s.gender,s.blood_group,s.parent_name,s.parent_phone_number,s.status,
             case when :year is null then s.branch else d.branch end,
             case when :year is null then s.year else d.study_year end,
             case when :year is null then s.semester else d.semester end)) like :search)
          order by s.student_id,s.id
          """ + chunkClause(offset),academicFilters(scope(year,null,student),branch,studyYear).addValue("search",term(search)).addValue("chunkOffset", offset),StudentProfileResponse.class);
    }

    public List<BusResponse> buses(Long year,boolean activeOnly,Long busId) {
        return list("""
          select b.id,b.bus_number,b.starting_point,b.ending_point,b.total_seats,b.status,
            i.id incharge_id,i.teacher_id incharge_teacher_id,i.name incharge_name,
            coalesce(s.n,0) student_count,coalesce(f.n,0) faculty_count,
            coalesce(s.n,0)+coalesce(f.n,0) occupied_seats,
            greatest(0,coalesce(b.total_seats,0)-coalesce(s.n,0)-coalesce(f.n,0)) available_seats
          from bus b left join incharge i on i.id=b.incharge_id
          left join (select bus_id,count(*) n from transport_allocation where academic_year_id=:year and status='ACTIVE' group by bus_id) s on s.bus_id=b.id
          left join (select bus_id,count(*) n from faculty_transport where academic_year_id=:year and status='ACTIVE' group by bus_id) f on f.bus_id=b.id
          where (:activeOnly=false or b.status='ACTIVE') and (:bus is null or b.id=:bus) order by b.bus_number,b.id
          """,new MapSqlParameterSource("year",year).addValue("activeOnly",activeOnly).addValue("bus",busId),BusResponse.class);
    }

    public List<Map<String,Object>> busChoices() {
        return jdbc.queryForList("select id,bus_number busNumber from bus order by bus_number,id", Map.of());
    }

    public List<ApplicationResponse> applications(Long year,Long bus,Long student,String status,String search) {
        return applications(year,bus,student,status,search,null,null);
    }

    public List<ApplicationResponse> applications(Long year,Long bus,Long student,String status,String search,String branch,Integer studyYear) {
        return applicationRows(year, bus, student, status, search, branch, studyYear, null);
    }

    public List<ApplicationResponse> staffApplications(Long actor, Long year, Long bus, String status, String branch, Integer studyYear) {
        return applicationRows(year, bus, null, status, null, branch, studyYear, actor);
    }

    private List<ApplicationResponse> applicationRows(Long year, Long bus, Long student, String status,
            String search, String branch, Integer studyYear, Long incharge) {
        return applicationRows(year, bus, student, status, search, branch, studyYear, incharge, null);
    }

    private List<ApplicationResponse> applicationRows(Long year, Long bus, Long student, String status,
            String search, String branch, Integer studyYear, Long incharge, Long offset) {
        return list("""
          select a.id,a.bus_id,a.boarding_point_id,a.student_id,
           coalesce(nullif(trim(a.student_name_snapshot),''),s.name) student_name,
           coalesce(nullif(trim(a.roll_number_snapshot),''),s.student_id) roll_number,
           coalesce(nullif(trim(a.bus_number_snapshot),''),b.bus_number) bus_number,
           coalesce(nullif(trim(a.starting_point_snapshot),''),b.starting_point) starting_point,
           coalesce(nullif(trim(a.ending_point_snapshot),''),b.ending_point) ending_point,
           coalesce(nullif(trim(a.boarding_point_snapshot),''),p.station_name) boarding_point_name,
           y.year_name academic_year,a.status,a.remarks,a.applied_at,a.reviewed_at
          from bus_application a join student s on s.id=a.student_id join bus b on b.id=a.bus_id
           join boarding_points p on p.id=a.boarding_point_id join academic_year y on y.id=a.academic_year_id
           left join student_academic_details d on d.student_id=a.student_id and d.academic_year_id=a.academic_year_id
          where (:year is null or a.academic_year_id=:year) and (:bus is null or a.bus_id=:bus)
           and (:incharge is null or %s)
           and (:student is null or a.student_id=:student) and (:status is null or a.status=:status)
           and (:search is null or lower(concat_ws(' ',s.name,s.student_id,b.bus_number,p.station_name,y.year_name,a.status,
             a.student_name_snapshot,a.roll_number_snapshot,a.bus_number_snapshot,a.boarding_point_snapshot)) like :search)
            and (:branch is null or lower(coalesce(d.branch,s.branch))=:branch)
            and (:studyYear is null or coalesce(d.study_year,s.year)=:studyYear)
          order by a.applied_at desc,a.id desc
          """.formatted(managed("a.bus_id","a.academic_year_id","a.applied_at")) + chunkClause(offset),academicFilters(scope(year,bus,student),branch,studyYear).addValue("incharge",incharge)
                .addValue("status",status).addValue("search",term(search)).addValue("chunkOffset", offset),ApplicationResponse.class);
    }

    public Map<String,Long> applicationSummary(Long year,Long bus) {
        return applicationSummary(year,bus,null);
    }

    public Map<String,Long> applicationSummary(Long year,Long bus,Long actor) {
        Map<String,Long> result=new LinkedHashMap<>();
        jdbc.query("""
                select a.status,count(*) n from bus_application a
                where (:year is null or a.academic_year_id=:year) and (:bus is null or a.bus_id=:bus)
                  and (:incharge is null or %s)
                group by a.status
                """.formatted(managed("a.bus_id","a.academic_year_id","a.applied_at")),
                scope(year,bus,null).addValue("incharge",actor),
                rs -> { result.put(rs.getString("status").toLowerCase(Locale.ROOT),rs.getLong("n")); });
        long total=result.values().stream().mapToLong(Long::longValue).sum();
        for(var status:com.web.sms.enums.ApplicationStatus.values())result.putIfAbsent(status.name().toLowerCase(Locale.ROOT),0L);
        result.put("registered",total);result.put("total",total);return result;
    }

    public List<FeeResponse> fees(Long year,Long bus,Long student,String search) {
        return fees(year,bus,student,search,null,null);
    }

    public List<FeeResponse> fees(Long year,Long bus,Long student,String search,String branch,Integer studyYear) {
        return feeRows(year,bus,student,search,null,branch,studyYear);
    }
    public List<FeeResponse> staffFees(Long year, Long incharge, String branch, Integer studyYear) {
        return feeRows(year, null, null, null, incharge, branch, studyYear);
    }
    private List<FeeResponse> feeRows(Long year,Long bus,Long student,String search,Long incharge,String branch,Integer studyYear){
        return list("""
          select f.id,y.year_name academic_year,f.total_amount,coalesce(f.paid_amount,0) paid_amount,
            greatest(0,f.total_amount-coalesce(f.paid_amount,0)) remaining_amount,
            case when f.total_amount>0 then coalesce(f.paid_amount,0)*100.0/f.total_amount else 0 end paid_percentage,
            f.status,coalesce(f.pass_eligible and y.active=true and a.status='ACTIVE',false) pass_eligible,
            y.active current_academic_year,coalesce(y.active=true and a.status='ACTIVE',false) current_allocation,
            s.student_id roll_number,s.name student_name,f.created_at,f.updated_at
          from fee f join student s on s.id=f.student_id join academic_year y on y.id=f.academic_year_id
            left join transport_allocation a on a.id=f.allocation_id
           left join student_academic_details d on d.student_id=f.student_id and d.academic_year_id=f.academic_year_id
          where (:year is null or f.academic_year_id=:year) and (:bus is null or a.bus_id=:bus)
            and (:incharge is null or %s)
            and (:student is null or f.student_id=:student)
            and (:search is null or lower(concat_ws(' ',s.student_id,s.name,y.year_name,f.status,f.total_amount,f.paid_amount,
              greatest(0,f.total_amount-coalesce(f.paid_amount,0)))) like :search)
            and (:branch is null or lower(coalesce(nullif(trim(a.branch_snapshot),''),d.branch,s.branch))=:branch)
            and (:studyYear is null or coalesce(a.study_year_snapshot,d.study_year,s.year)=:studyYear)
          order by y.start_date desc,s.student_id,f.id
          """.formatted(managed("a.bus_id","f.academic_year_id","a.allocated_at")),academicFilters(scope(year,bus,student),branch,studyYear).addValue("incharge",incharge).addValue("search",term(search)),FeeResponse.class);
    }

    public List<PassResponse> passes(Long year,Long bus,Long student,String search) {
        return passes(year,bus,student,search,null,null);
    }

    public List<PassResponse> passes(Long year,Long bus,Long student,String search,String branch,Integer studyYear) {
        return passRows(year,bus,student,search,null,branch,studyYear);
    }
    public List<PassResponse> staffPasses(Long year, Long incharge, String branch, Integer studyYear) {
        return passRows(year, null, null, null, incharge, branch, studyYear);
    }
    private List<PassResponse> passRows(Long year,Long bus,Long student,String search,Long incharge,String branch,Integer studyYear){
        return list("""
          select p.id,p.pass_number,p.status,p.valid_from,p.valid_until,p.verification_token,
            coalesce(p.generated_at,p.created_at) generated_at,y.year_name academic_year,
            coalesce(nullif(trim(a.student_name_snapshot),''),s.name) student_name,
            coalesce(nullif(trim(a.roll_number_snapshot),''),s.student_id) roll_number,
            coalesce(nullif(trim(a.branch_snapshot),''),d.branch,s.branch) branch,
            coalesce(a.study_year_snapshot,d.study_year,s.year) year,coalesce(a.semester_snapshot,d.semester,s.semester) semester,
            coalesce(nullif(trim(a.phone_number_snapshot),''),s.phone_number) phone_number,
            coalesce(nullif(trim(a.bus_number_snapshot),''),b.bus_number) bus_number,
            coalesce(nullif(trim(a.starting_point_snapshot),''),b.starting_point) starting_point,
            coalesce(nullif(trim(a.ending_point_snapshot),''),b.ending_point) ending_point,
            coalesce(nullif(trim(a.boarding_point_snapshot),''),bp.station_name) boarding_point,
            (s.photo_data is not null and octet_length(s.photo_data)>0) photo_available
          from bus_pass p join student s on s.id=p.student_id join academic_year y on y.id=p.academic_year_id
            join transport_allocation a on a.id=p.allocation_id join bus b on b.id=a.bus_id join boarding_points bp on bp.id=a.boarding_point_id
           left join student_academic_details d on d.student_id=p.student_id and d.academic_year_id=p.academic_year_id
          where (:year is null or p.academic_year_id=:year) and (:bus is null or a.bus_id=:bus)
            and (:incharge is null or %s)
            and (:student is null or p.student_id=:student)
            and (:search is null or lower(concat_ws(' ',p.pass_number,s.name,s.student_id,b.bus_number,a.bus_number_snapshot,p.status)) like :search)
            and (:branch is null or lower(coalesce(nullif(trim(a.branch_snapshot),''),d.branch,s.branch))=:branch)
            and (:studyYear is null or coalesce(a.study_year_snapshot,d.study_year,s.year)=:studyYear)
          order by y.start_date desc,s.student_id,p.id desc
          """.formatted(managed("a.bus_id","p.academic_year_id","coalesce(p.generated_at,p.created_at)")),academicFilters(scope(year,bus,student),branch,studyYear).addValue("incharge",incharge).addValue("search",term(search)),PassResponse.class);
    }
    public List<InchargeStudentResponse> inchargeStudents(Long bus,Long year,String search,String branch,Integer studyYear,Long point,String payment,String pass) {
        return studentRows(bus,year,search,branch,studyYear,point,payment,pass,null);
    }
    public List<InchargeStudentResponse> staffStudents(Long actor,Long year,String search,String branch,Integer studyYear,Long point,String payment,String pass){return studentRows(null,year,search,branch,studyYear,point,payment,pass,actor);}
    private List<InchargeStudentResponse> studentRows(Long bus,Long year,String search,String branch,Integer studyYear,Long point,String payment,String pass,Long incharge) {
        return studentRows(bus, year, search, branch, studyYear, point, payment, pass, incharge, null);
    }

    private List<InchargeStudentResponse> studentRows(Long bus,Long year,String search,String branch,Integer studyYear,Long point,String payment,String pass,Long incharge, Long offset){
        return list("""
          select a.id allocation_id,s.id student_id,
           coalesce(nullif(trim(a.student_name_snapshot),''),s.name) name,
           coalesce(nullif(trim(a.roll_number_snapshot),''),s.student_id) roll_number,
           s.email,coalesce(nullif(trim(a.phone_number_snapshot),''),s.phone_number) phone_number,
           s.dob,s.gender,s.address,coalesce(nullif(trim(a.branch_snapshot),''),d.branch,s.branch) branch,
           coalesce(a.study_year_snapshot,d.study_year,s.year) year,coalesce(a.semester_snapshot,d.semester,s.semester) semester,
           s.blood_group,s.parent_name,s.parent_phone_number,y.year_name academic_year,
           coalesce(nullif(trim(a.boarding_point_snapshot),''),bp.station_name) boarding_point,
           coalesce(app.status,'APPROVED') application_status,a.status transportation_status,
           coalesce(f.total_amount,0) required_fee,coalesce(f.paid_amount,0) paid_amount,
           greatest(0,coalesce(f.total_amount,0)-coalesce(f.paid_amount,0)) remaining_fee,
           coalesce(f.status,'PENDING') fee_status,coalesce(p.status,'INACTIVE') pass_status
          from transport_allocation a join student s on s.id=a.student_id join academic_year y on y.id=a.academic_year_id
           join boarding_points bp on bp.id=a.boarding_point_id left join bus_application app on app.id=a.application_id
           left join student_academic_details d on d.student_id=a.student_id and d.academic_year_id=a.academic_year_id
           left join fee f on f.student_id=a.student_id and f.academic_year_id=a.academic_year_id
           left join bus_pass p on p.id=(select max(p2.id) from bus_pass p2 where p2.student_id=a.student_id and p2.academic_year_id=a.academic_year_id)
          where (:bus is null or a.bus_id=:bus) and (:year is null or a.academic_year_id=:year)
           and (:incharge is null or %s)
           and (:search is null or lower(concat_ws(' ',s.student_id,s.name,s.email,s.phone_number,s.address,d.branch,d.study_year,d.semester,bp.station_name,f.status,p.status,y.year_name)) like :search)
           and (:branch is null or lower(coalesce(nullif(trim(a.branch_snapshot),''),d.branch,s.branch))=:branch)
           and (:studyYear is null or coalesce(a.study_year_snapshot,d.study_year,s.year)=:studyYear)
           and (:point is null or a.boarding_point_id=:point) and (:payment is null or f.status=:payment)
           and (:pass is null or (:pass='ACTIVE' and exists(select 1 from bus_pass active_pass where active_pass.allocation_id=a.id and active_pass.status='ACTIVE'))
             or (:pass='INACTIVE' and not exists(select 1 from bus_pass active_pass where active_pass.allocation_id=a.id and active_pass.status='ACTIVE')))
          order by y.start_date desc,s.student_id,a.id desc
          """.formatted(managed("a.bus_id","a.academic_year_id","a.allocated_at")) + chunkClause(offset),academicFilters(scope(year,bus,null),branch,studyYear).addValue("incharge",incharge).addValue("search",term(search)).addValue("point",point).addValue("payment",payment).addValue("pass",pass).addValue("chunkOffset", offset),InchargeStudentResponse.class);
    }

    public List<PaymentResponse> payments(Long year,Long bus,Long student,java.time.LocalDateTime from,java.time.LocalDateTime to,String status,String mode,String search) {
        return paymentRows(year,bus,student,from,to,status,mode,search,null,null,null);
    }
    public List<PaymentResponse> staffPayments(Long actor, Long year, java.time.LocalDateTime from,
            java.time.LocalDateTime to, String status, String mode, String search, String branch, Integer studyYear) {
        return paymentRows(year, null, null, from, to, status, mode, search, actor, branch, studyYear);
    }
    private List<PaymentResponse> paymentRows(Long year,Long bus,Long student,java.time.LocalDateTime from,java.time.LocalDateTime to,String status,String mode,String search,Long incharge,String branch,Integer studyYear){
        return list("""
          select p.id,p.order_id,p.transaction_id,p.amount,p.status,p.paid_at,p.created_at,p.gateway_name,p.failure_reason,p.error_code,p.event_source,
           s.name student_name,s.student_id roll_number,s.email,s.phone_number,
           coalesce(nullif(trim(a.branch_snapshot),''),d.branch,s.branch) branch,
           coalesce(a.study_year_snapshot,d.study_year,s.year) year,coalesce(a.semester_snapshot,d.semester,s.semester) semester,
           y.year_name academic_year,coalesce(f.total_amount,0) total_fee,coalesce(f.paid_amount,0) paid_till_now,
           greatest(0,coalesce(f.total_amount,0)-coalesce(f.paid_amount,0)) pending_amount
          from payment p join student s on s.id=p.student_id join fee f on f.id=p.fee_id
           join academic_year y on y.id=f.academic_year_id left join transport_allocation a on a.id=f.allocation_id
           left join student_academic_details d on d.student_id=p.student_id and d.academic_year_id=f.academic_year_id
          where (:year is null or f.academic_year_id=:year) and (:bus is null or a.bus_id=:bus) and (:student is null or p.student_id=:student)
           and (:incharge is null or %s)
           and (:fromDate is null or coalesce(p.paid_at,p.created_at)>=:fromDate) and (:toDate is null or coalesce(p.paid_at,p.created_at)<:toDate)
           and (:status is null or p.status=:status) and (:mode is null or upper(p.gateway_name)=:mode)
           and (:branch is null or lower(coalesce(nullif(trim(a.branch_snapshot),''),d.branch,s.branch))=:branch)
           and (:studyYear is null or coalesce(a.study_year_snapshot,d.study_year,s.year)=:studyYear)
           and (:search is null or lower(concat_ws(' ',s.student_id,s.name,s.email,s.phone_number,p.transaction_id,p.order_id)) like :search)
          order by coalesce(p.paid_at,p.created_at) desc,p.id desc
          """.formatted(managed("a.bus_id","f.academic_year_id","a.allocated_at")),academicFilters(scope(year,bus,student),branch,studyYear).addValue("incharge",incharge).addValue("fromDate",from).addValue("toDate",to).addValue("status",status).addValue("mode",mode).addValue("search",term(search)),PaymentResponse.class);
    }

    public List<AllocationHistoryResponse> allocations(Long student) {
        return allocations(student, null);
    }

    List<AllocationHistoryResponse> allocations(Long student, Long actor) {
        return list("""
          select a.id,y.year_name academic_year,a.status,a.allocated_at,a.deactivated_at,
           coalesce(nullif(trim(a.bus_number_snapshot),''),b.bus_number) bus_number,
           coalesce(nullif(trim(a.starting_point_snapshot),''),b.starting_point) starting_point,
           coalesce(nullif(trim(a.ending_point_snapshot),''),b.ending_point) ending_point,
           coalesce(nullif(trim(a.boarding_point_snapshot),''),p.station_name) boarding_point,
           coalesce(nullif(trim(a.incharge_name_snapshot),''),i.name) incharge_name,
           coalesce(nullif(trim(a.incharge_teacher_id_snapshot),''),i.teacher_id) incharge_teacher_id
          from transport_allocation a join academic_year y on y.id=a.academic_year_id
           join bus b on b.id=a.bus_id join boarding_points p on p.id=a.boarding_point_id left join incharge i on i.id=b.incharge_id
          where a.student_id=:student and (:incharge is null or %s) order by a.allocated_at,a.id
          """.formatted(managed("a.bus_id","a.academic_year_id","a.allocated_at")),scope(null,null,student).addValue("incharge",actor),AllocationHistoryResponse.class);
    }

    public List<TransferResponse> transfers(Long year,Long bus,Long student,String status) {
        return transfers(year,bus,student,status,null,null);
    }

    public List<TransferResponse> transfers(Long year,Long bus,Long student,String status,String branch,Integer studyYear) {
        return transferRows(year, bus, student, status, branch, studyYear, null);
    }

    public List<TransferResponse> staffTransfers(Long actor, Long year, Long bus, String branch, Integer studyYear) {
        return transferRows(year, bus, null, null, branch, studyYear, actor);
    }

    private List<TransferResponse> transferRows(Long year, Long bus, Long student, String status,
            String branch, Integer studyYear, Long incharge) {
        return list("""
          select t.id,t.current_bus_id,t.requested_bus_id,t.academic_year_id,c.bus_number current_bus_number,b.bus_number requested_bus_number,
           cp.station_name current_boarding_point,bp.station_name requested_boarding_point,
           c.starting_point current_starting_point,c.ending_point current_ending_point,
           b.starting_point requested_starting_point,b.ending_point requested_ending_point,b.available_seats requested_available_seats,
           coalesce(oi.name,ci.name) old_incharge_name,coalesce(ni.name,bi.name) new_incharge_name,
           s.name student_name,s.student_id student_roll_number,y.year_name academic_year,
           t.status,t.reason,t.remarks,t.requested_at,t.processed_at,t.old_incharge_decision_at,t.new_incharge_decision_at,t.completed_at
          from transfer_request t join student s on s.id=t.student_id join academic_year y on y.id=t.academic_year_id
           join bus c on c.id=t.current_bus_id join bus b on b.id=t.requested_bus_id
           left join boarding_points cp on cp.id=t.current_boarding_point_id left join boarding_points bp on bp.id=t.requested_boarding_point_id
           left join incharge oi on oi.id=t.old_incharge_id left join incharge ni on ni.id=t.new_incharge_id
           left join incharge ci on ci.id=c.incharge_id left join incharge bi on bi.id=b.incharge_id
           left join student_academic_details d on d.student_id=t.student_id and d.academic_year_id=t.academic_year_id
          where (:year is null or t.academic_year_id=:year) and (:bus is null or t.current_bus_id=:bus or t.requested_bus_id=:bus)
           and (:incharge is null or %s)
           and (:student is null or t.student_id=:student) and (:status is null or t.status=:status)
            and (:branch is null or lower(coalesce(d.branch,s.branch))=:branch)
            and (:studyYear is null or coalesce(d.study_year,s.year)=:studyYear)
          order by t.id desc
          """.formatted(managed("t.current_bus_id","t.academic_year_id","t.requested_at") + " or " + managed("t.requested_bus_id","t.academic_year_id","t.requested_at")),academicFilters(scope(year,bus,student),branch,studyYear).addValue("incharge",incharge)
                .addValue("status",status),TransferResponse.class);
    }
}
