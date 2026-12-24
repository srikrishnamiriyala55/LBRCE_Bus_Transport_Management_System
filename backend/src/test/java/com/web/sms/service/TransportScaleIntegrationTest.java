package com.web.sms.service;

import com.web.sms.dto.response.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.jdbc.datasource.DelegatingDataSource;
import javax.sql.DataSource;
import java.sql.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

/** Opt-in only: requires the disposable synthetic fixture, never a production database. */
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={"server.address=127.0.0.1","spring.flyway.enabled=false","btms.seed.enabled=false","btms.mail.enabled=false","otp.enabled=true","otp.hash-secret=isolated-scale-test-otp-key-never-use-in-production-0123456789","jwt.secret=isolated-scale-test-signing-key-never-use-in-production-0123456789","razorpay.webhook-secret=isolated-test-webhook-secret"})
@Import(TransportScaleIntegrationTest.Counting.class)
@EnabledIfEnvironmentVariable(named="BTMS_SCALE_TEST",matches="true")
class TransportScaleIntegrationTest {
    @Autowired TransportReadService reads;
    @Autowired DashboardReadService dashboards;
    @Autowired StudentHistoryService histories;
    @Autowired StudentDashboardReadService studentDashboards;
    @Autowired DataSource dataSource;
    @Autowired ApplicationService applicationService;
    @Autowired FacultyTransportService facultyService;
    @Autowired AdminService admins;
    @Autowired AuthService auth;
    @Autowired FeeService fees;
    @Autowired com.web.sms.repository.FeeRepository feeRepository;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactions;
    @Autowired RazorpayPaymentService razorpay;
    @Autowired com.web.sms.repository.AcademicYearRepository years;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired com.web.sms.security.JwtTokenProvider tokens;
    @Autowired PassService passes;
    @Autowired tools.jackson.databind.ObjectMapper mapper;
    @org.springframework.boot.test.web.server.LocalServerPort int port;
    @org.springframework.test.context.bean.override.mockito.MockitoBean TransactionalEmailService mail;
    static final ThreadLocal<AtomicInteger> statements=ThreadLocal.withInitial(AtomicInteger::new);
    @BeforeEach void guard()throws Exception{
        try(var c=dataSource.getConnection()){
            assertTrue(c.getMetaData().getURL().contains("127.0.0.1:13307/"),"Scale tests require the isolated local database");
        }
        statements.get().set(0);
    }
    @Test void eightThousandStudentsAndLateMatchesUseOneQuery(){
        long start=System.nanoTime();var rows=reads.students(null,null,2L);
        assertEquals(8000,rows.size());assertEquals(1,statements.get().get());
        statements.get().set(0);var match=reads.students("AUD08000",null,2L);
        assertEquals(1,match.size());assertEquals("AUD08000",match.getFirst().getRollNumber());assertEquals(1,statements.get().get());
        assertTrue(reads.students("unmatched-search",null,2L).isEmpty());
        assertEquals(2000,reads.students(null,"MBA",2L).size());
        System.out.println("SCALE students=8000 queryCount=1 totalReadAndFilterMs="+(System.nanoTime()-start)/1_000_000);
    }
    @Test void historicalSnapshotsAndBusScopesRemainCorrect(){
        var apps=reads.applications(1L,160L,null,null,null);assertEquals(50,apps.size());assertTrue(apps.stream().allMatch(a->a.getBusNumber().equals("SNAPBUS160")));
        var students=reads.inchargeStudents(160L,2L,null,null,null,null,null,null);assertEquals(50,students.size());assertTrue(students.stream().allMatch(s->s.rollNumber.startsWith("SNAP")));
        assertEquals(100,reads.inchargeStudents(160L,null,null,null,null,null,null,null).size());
        var fees=reads.fees(1L,160L,null,null);assertEquals(50,fees.size());assertTrue(fees.stream().allMatch(f->f.getAcademicYear().equals("2025-26")));
        var passes=reads.passes(1L,160L,null,null);assertFalse(passes.isEmpty());assertTrue(passes.stream().allMatch(p->p.getBusNumber().equals("SNAPBUS160")));
        var payments=reads.payments(1L,160L,null,null,null,null,null,null);assertFalse(payments.isEmpty());assertTrue(payments.stream().allMatch(p->p.getAcademicYear().equals("2025-26")));
        var history=histories.history(8000L);assertEquals(2,history.size());assertFalse(history.getFirst().getAllocations().isEmpty());
        assertEquals(1,histories.history(8000L,Set.of(1L)).size());assertTrue(histories.history(8000L,Set.of()).isEmpty());
    }
    @Test void dashboardsAndBusListsHaveBoundedQueryCounts(){
        var buses=reads.buses(2L,true,null);assertEquals(160,buses.size());assertEquals(1,statements.get().get());
        assertTrue(buses.stream().allMatch(b->b.getStudentCount()==50&&b.getAvailableSeats()==10));
        statements.get().set(0);long start=System.nanoTime();var dashboard=dashboards.admin().getData();
        assertEquals(8000L,((Number)dashboard.get("totalStudents")).longValue());
        assertEquals(1,statements.get().get());
        assertEquals(0L,((Number)dashboard.get("fullBuses")).longValue());
        assertEquals("2026-27",dashboard.get("activeAcademicYear"));
        System.out.println("SCALE dashboard queries="+statements.get().get()+" ms="+(System.nanoTime()-start)/1_000_000);
        var student=studentDashboards.dashboard(8000L).getData();assertEquals("ALLOCATED",student.get("transportationStatus"));assertEquals(false,student.get("canApply"));
    }
    @Test void boundedConcurrentReadsCompleteWithoutMissingRows()throws Exception{
        ExecutorService workers=Executors.newFixedThreadPool(12);long start=System.nanoTime();
        try{
            List<Callable<Integer>> requests=new ArrayList<>();
            for(int i=0;i<48;i++){final long bus=(i%160)+1;requests.add(()->reads.inchargeStudents(bus,2L,null,null,null,null,null,null).size());}
            for(var result:workers.invokeAll(requests,60,TimeUnit.SECONDS)){assertFalse(result.isCancelled());assertEquals(50,result.get());}
            System.out.println("SCALE concurrentRequests=48 workerConcurrency=12 ms="+(System.nanoTime()-start)/1_000_000);
        }finally{workers.shutdownNow();}
    }

    @Test void versionedAssetsAreCacheableAndApiResponsesAreNot() throws Exception {
        var asset = get("/assets/cache-probe-D91uyg7e.js", "test");
        assertEquals(200, asset.statusCode());
        String cacheControl = asset.headers().firstValue("Cache-Control").orElseThrow();
        assertTrue(cacheControl.contains("max-age=31536000"));
        assertTrue(cacheControl.contains("immutable"));
        assertTrue(cacheControl.contains("public"));
        var health = get("/api/public/health", "test");
        assertEquals(200, health.statusCode());
        assertTrue(health.headers().firstValue("Cache-Control").orElseThrow().contains("no-store"));
        assertEquals("2026-27", mapper.readTree(health.body()).path("activeAcademicYear").asText());
    }

    @Test void reactivationRequiresFreshApplicationAndCarriesOnlySameYearPayments() throws Exception {
        long student = insert("""
                insert into student(student_id,name,email,password,branch,year,semester,status,photo_data,created_at,updated_at)
                values('AUDIT_REACTIVATION','Reactivation test','reactivation@example.invalid','test','CSE',2,3,'ACTIVE',X'FFD8FF',NOW(),NOW())
                """);
        Long point = jdbc.queryForObject("select min(id) from boarding_points where bus_id=160 and status='ACTIVE'",Long.class);
        Long tariff = jdbc.queryForObject("select fee_amount from boarding_points where id=?",Long.class,point);
        try {
            jdbc.update("""
                    insert into student_academic_details(student_id,academic_year_id,branch,study_year,semester,status,created_at,updated_at)
                    values(?,2,'CSE',2,3,'ACTIVE',NOW(),NOW())
                    """, student);
            var request = new com.web.sms.dto.request.BusApplicationRequest();
            request.setBusId(160L);
            request.setBoardingPointId(point);
            var first = applicationService.submitApplication(student, request);
            String adminToken = tokens.generateToken(new com.web.sms.security.UserPrincipal(1L,
                    "auditadmin", "", com.web.sms.enums.Role.ADMIN, "Audit Admin", "ACTIVE"));
            try (var client = java.net.http.HttpClient.newHttpClient()) {
                var oldCancelRequest = java.net.http.HttpRequest.newBuilder(java.net.URI.create(
                        "http://127.0.0.1:" + port + "/api/admin/applications/" + first.getId()))
                        .header("Authorization", "Bearer " + adminToken)
                        .DELETE().build();
                var response = client.send(oldCancelRequest, java.net.http.HttpResponse.BodyHandlers.discarding());
                assertEquals(405, response.statusCode());
                assertEquals("PUT", response.headers().firstValue("Allow").orElseThrow());
            }
            assertEquals("PENDING", jdbc.queryForObject("select status from bus_application where id=?", String.class, first.getId()));
            applicationService.approveApplication(first.getId(), "AUDIT_REACTIVATION");
            long fee = jdbc.queryForObject("select id from fee where student_id=? and academic_year_id=2",Long.class,student);
            var payment = new com.web.sms.dto.request.AdminManualPaymentRequest();
            long firstPayment = (tariff + 1) / 2;
            payment.setAmount(firstPayment);
            payment.setReference("LOCAL-COUNTER-RECEIPT");
            fees.recordManualPayment(fee, payment, "AUDIT_REACTIVATION");
            long manualId = jdbc.queryForObject("select id from payment where fee_id=? and gateway_name='ADMIN_MANUAL'", Long.class, fee);
            long onlineId = new org.springframework.transaction.support.TransactionTemplate(transactions).execute(status -> {
                var lockedFee = feeRepository.findByIdForUpdate(fee).orElseThrow();
                var online = new com.web.sms.entity.Payment();
                online.setFee(lockedFee);
                online.setStudent(lockedFee.getStudent());
                online.setOrderId("local-test-order-" + student);
                online.setGatewayName("RAZORPAY");
                online.setAmount(tariff - firstPayment);
                fees.confirmCapturedPayment(lockedFee, online, "local-test-payment", "{}", "RAZORPAY_WEBHOOK", false);
                return online.getId();
            });
            String revokedPassToken = jdbc.queryForObject("select verification_token from bus_pass where student_id=?",String.class,student);
            assertNotNull(passes.verifyPass(revokedPassToken).getPassNumber());
            String oldToken = tokens.generateToken(new com.web.sms.security.UserPrincipal(student,
                    "AUDIT_REACTIVATION", "", com.web.sms.enums.Role.STUDENT, "Reactivation test", "ACTIVE"));
            String otherStudentToken = tokens.generateToken(new com.web.sms.security.UserPrincipal(8000L,
                    "AUD08000", "", com.web.sms.enums.Role.STUDENT, "Other student", "ACTIVE"));
            String inchargeToken = tokens.generateToken(new com.web.sms.security.UserPrincipal(160L,
                    "AUDT160", "", com.web.sms.enums.Role.INCHARGE, "Assigned in-charge", "ACTIVE"));
            String manualReceipt = assertReceipt("student", manualId, oldToken, "Manual (transport office)");
            assertTrue(manualReceipt.contains("Remaining due after payment: INR 10,000.00"), manualReceipt);
            String onlineReceipt = assertReceipt("student", onlineId, oldToken, "Online (Razorpay)");
            assertTrue(onlineReceipt.contains("Remaining due after payment: INR 0.00"), onlineReceipt);
            assertEquals(manualReceipt, assertReceipt("admin", manualId, adminToken, "Manual (transport office)"));
            assertEquals(onlineReceipt, assertReceipt("admin", onlineId, adminToken, "Online (Razorpay)"));
            String adminReceiptPath = "/api/admin/payments/" + manualId + "/receipt";
            assertEquals(403, get(adminReceiptPath, oldToken).statusCode());
            assertEquals(403, get(adminReceiptPath, inchargeToken).statusCode());
            assertEquals(404, get("/api/student/payments/" + manualId + "/receipt", otherStudentToken).statusCode());
            long failed = insert("insert into payment (amount, status, created_at, fee_id, student_id) values (100, 'FAILED', now(), " + fee + ", " + student + ")");
            assertEquals(404, get("/api/student/payments/" + failed + "/receipt", oldToken).statusCode());
            assertEquals(404, get("/api/admin/payments/" + failed + "/receipt", adminToken).statusCode());

            assertThrows(com.web.sms.exception.BadRequestException.class,
                    () -> admins.updateStudentStatus(student, "INACTIVE", "Deactivate AUD08000", "AUDIT_REACTIVATION"));
            assertEquals("ACTIVE", jdbc.queryForObject("select status from student where id=?", String.class, student));
            admins.updateStudentStatus(student, "INACTIVE", "Deactivate AUDIT_REACTIVATION", "AUDIT_REACTIVATION");
            admins.updateStudentStatus(student, "ACTIVE", null, "AUDIT_REACTIVATION");
            assertEquals(401, get("/api/student/dashboard", oldToken).statusCode());
            assertThrows(com.web.sms.exception.ResourceNotFoundException.class, () -> passes.passPhotoByToken(revokedPassToken));
            var dashboard = studentDashboards.dashboard(student).getData();
            assertEquals(true, dashboard.get("canApply"));
            assertNull(dashboard.get("totalFee"));
            assertFalse(fees.getStudentFees(student).getFirst().isCurrentAllocation());
            request.setBusId(159L);
            request.setBoardingPointId(jdbc.queryForObject("select min(id) from boarding_points where bus_id=159 and status='ACTIVE'",Long.class));
            var second = applicationService.submitApplication(student, request);
            assertNotEquals(first.getId(), second.getId());
            applicationService.approveApplication(second.getId(), "AUDIT_REACTIVATION");
            var feeAfter = fees.getStudentFees(student).getFirst();
            assertEquals(fee, feeAfter.getId());
            assertEquals(tariff, feeAfter.getPaidAmount());
            assertEquals(0L, feeAfter.getRemainingAmount());
            assertTrue(feeAfter.isCurrentAllocation());
            assertEquals(1, jdbc.queryForObject("select count(*) from bus_pass where student_id=? and status='ACTIVE'",Integer.class,student));
            var formerBusHistory = histories.staffHistory(student, 160L, reads.allowedHistoryYears(student, 160L));
            assertEquals(1, formerBusHistory.getFirst().getAllocations().size());
            assertEquals("AUDIT160", formerBusHistory.getFirst().getAllocations().getFirst().getBusNumber());
            assertTrue(formerBusHistory.getFirst().getFees().isEmpty());
        } finally {
            jdbc.update("delete from notification where recipient_roll_number='AUDIT_REACTIVATION'");
            jdbc.update("delete from audit_log where user_id='AUDIT_REACTIVATION'");
            jdbc.update("delete from payment where student_id=?",student);
            jdbc.update("delete from bus_pass where student_id=?",student);
            jdbc.update("delete from fee where student_id=?",student);
            jdbc.update("delete from transport_allocation where student_id=?",student);
            jdbc.update("delete from bus_application where student_id=?",student);
            jdbc.update("delete from student_academic_details where student_id=?",student);
            jdbc.update("delete from student where id=?",student);
        }
    }

    private String assertReceipt(String portal, long id, String token, String mode) throws Exception {
        byte[] bytes;
        try (var client = java.net.http.HttpClient.newHttpClient()) {
            var request = java.net.http.HttpRequest.newBuilder(java.net.URI.create(
                    "http://127.0.0.1:" + port + "/api/" + portal + "/payments/" + id + "/receipt"))
                    .header("Authorization", "Bearer " + token).build();
            var response = client.send(request, java.net.http.HttpResponse.BodyHandlers.ofByteArray());
            assertEquals(200, response.statusCode());
            assertEquals("application/pdf", response.headers().firstValue("Content-Type").orElseThrow());
            assertTrue(response.headers().firstValue("Cache-Control").orElseThrow().contains("no-store"));
            assertTrue(response.headers().firstValue("Content-Disposition").orElseThrow().contains("fee-receipt-BTMS-" + id + ".pdf"));
            bytes = response.body();
        }
        var pdf = new com.lowagie.text.pdf.PdfReader(bytes);
        try {
            assertEquals(1, pdf.getNumberOfPages());
            String text = new com.lowagie.text.pdf.parser.PdfTextExtractor(pdf).getTextFromPage(1);
            assertTrue(text.contains("TRANSPORT FEE RECEIPT"), text);
            assertTrue(text.contains("BTMS-" + id), text);
            assertTrue(text.contains(mode), text);
            assertTrue(text.contains("Rupees ten thousand only"), text);
            return text;
        } finally {
            pdf.close();
        }
    }
    @Test void simultaneousStudentAndFacultyCannotTakeTheSameLastSeat()throws Exception{
        long teacher=insert("insert into incharge(teacher_id,name,email,password,status,department,designation) values('AUDIT_CONCURRENCY','Concurrency Test','concurrency@example.invalid','unused-test-password','ACTIVE','CSE','Professor')");
        long bus=insert("insert into bus(bus_number,incharge_id,starting_point,ending_point,total_seats,available_seats,status) values('AUDIT_CONCURRENCY',"+teacher+",'Test Origin','Test Campus',1,1,'ACTIVE')");
        long point=insert("insert into boarding_points(bus_id,station_name,fee_amount,order_index,status,created_at,updated_at) values("+bus+",'Test Point',20000,0,'ACTIVE',NOW(),NOW())");
        long student=insert("insert into student(student_id,name,email,password,branch,year,semester,status,created_at,updated_at) values('AUDIT_CONCURRENCY','Concurrency Student','concurrency-student@example.invalid','unused-test-password','CSE',3,6,'ACTIVE',NOW(),NOW())");
        long app=insert("insert into bus_application(student_id,bus_id,boarding_point_id,academic_year_id,status,applied_at,created_at,updated_at) values("+student+","+bus+","+point+",2,'PENDING',NOW(),NOW(),NOW())");
        ExecutorService workers=Executors.newFixedThreadPool(2);CountDownLatch start=new CountDownLatch(1);
        var admin=new com.web.sms.security.UserPrincipal(1L,"AUDIT_CONCURRENCY","",com.web.sms.enums.Role.ADMIN,"Audit Admin","ACTIVE");
        var faculty=new com.web.sms.dto.request.FacultyTransportRequest("AUDIT_CONCURRENCY","Concurrency Faculty","CSE","Professor","faculty@example.invalid","9000000000","Test Campus","","",null,bus,point,"ACTIVE");
        try{
            var studentResult=workers.submit(()->{start.await();try{applicationService.approveApplication(app,"AUDIT_CONCURRENCY");return true;}catch(com.web.sms.exception.BadRequestException expected){return false;}});
            var facultyResult=workers.submit(()->{start.await();try{facultyService.save(admin,null,2L,faculty);return true;}catch(com.web.sms.exception.BadRequestException expected){return false;}});
            start.countDown();assertNotEquals(studentResult.get(30,TimeUnit.SECONDS),facultyResult.get(30,TimeUnit.SECONDS));
            long occupied=jdbc.queryForObject("select (select count(*) from transport_allocation where bus_id=? and status='ACTIVE')+(select count(*) from faculty_transport where bus_id=? and status='ACTIVE')",Long.class,bus,bus);
            assertEquals(1,occupied);assertEquals(0,jdbc.queryForObject("select available_seats from bus where id=?",Integer.class,bus));
        }finally{
            workers.shutdownNow();
            jdbc.update("delete from notification where recipient_roll_number='AUDIT_CONCURRENCY'");jdbc.update("delete from audit_log where user_id='AUDIT_CONCURRENCY'");
            jdbc.update("delete from faculty_transport where bus_id=?",bus);jdbc.update("delete from fee where student_id=?",student);
            jdbc.update("delete from transport_allocation where student_id=?",student);jdbc.update("delete from bus_application where student_id=?",student);
            jdbc.update("delete from student where id=?",student);jdbc.update("delete from boarding_points where id=?",point);jdbc.update("delete from bus where id=?",bus);jdbc.update("delete from incharge where id=?",teacher);
        }
    }
    @Test void realHttpRolesAndOtpSeparationAreEnforced()throws Exception{
        String admin=tokens.generateToken(new com.web.sms.security.UserPrincipal(1L,"auditadmin","",com.web.sms.enums.Role.ADMIN,"Audit Admin","ACTIVE"));
        String teacher=tokens.generateToken(new com.web.sms.security.UserPrincipal(160L,"AUDT160","",com.web.sms.enums.Role.INCHARGE,"Teacher","ACTIVE"));
        String student=tokens.generateToken(new com.web.sms.security.UserPrincipal(8000L,"AUD08000","",com.web.sms.enums.Role.STUDENT,"Student","ACTIVE"));
        var all=get("/api/admin/students?academicYearId=2",admin);assertEquals(200,all.statusCode());assertEquals(8000,mapper.readTree(all.body()).size());
        var faculty = get("/api/admin/faculty/overview?compact=true",admin);
        assertEquals(200,faculty.statusCode());
        var facultyOptions = mapper.readTree(faculty.body()).path("options");
        assertEquals(160,facultyOptions.path("buses").size());
        assertFalse(facultyOptions.has("points"));
        assertEquals(200,get("/api/incharge/faculty/boarding-points?academicYearId=2&busId=160",teacher).statusCode());
        assertEquals(403,get("/api/incharge/faculty/boarding-points?academicYearId=2&busId=159",teacher).statusCode());
        var firstChunk = get("/api/admin/students?academicYearId=2&offset=0",admin);
        assertEquals(200,firstChunk.statusCode());
        assertEquals(250,mapper.readTree(firstChunk.body()).size());
        assertEquals("250",firstChunk.headers().firstValue("X-Next-Offset").orElseThrow());
        var lastMatch = get("/api/admin/students?academicYearId=2&offset=0&search=AUD08000",admin);
        assertEquals("AUD08000",mapper.readTree(lastMatch.body()).get(0).path("rollNumber").asText());
        var reportChunk = get("/api/admin/reports/students?academicYearId=2&unpaged=false&page=0&size=250",admin);
        assertEquals(200,reportChunk.statusCode());
        assertEquals(250,mapper.readTree(reportChunk.body()).path("content").size());
        assertFalse(all.body().contains("photoData"));assertFalse(all.body().contains("password"));
        for(String section:List.of("applications","fees","reports/students")){
            var response=get("/api/admin/"+section+"?academicYearId=1",admin);
            assertEquals(200,response.statusCode(),section);assertEquals(8000,mapper.readTree(response.body()).size(),section);
        }
        for(String section:List.of("students","applications","reports/students")){
            var response=get("/api/incharge/"+section+"?academicYearId=1&unpaged=true",teacher);
            assertEquals(200,response.statusCode(),section);assertEquals(50,mapper.readTree(response.body()).path("content").size(),section);
        }
        for(String section:List.of("fees","passes","payments")){
            var response=get("/api/incharge/"+section+"?academicYearId=1",teacher);
            assertEquals(200,response.statusCode(),section);assertFalse(mapper.readTree(response.body()).isEmpty(),section);
            for(var row:mapper.readTree(response.body()))assertEquals("2025-26",row.path("academicYear").asText());
        }
        var scoped=get("/api/incharge/students?academicYearId=2&unpaged=true",teacher);assertEquals(200,scoped.statusCode());assertEquals(50,mapper.readTree(scoped.body()).path("content").size());
        assertEquals(403,get("/api/admin/students",student).statusCode());
        assertEquals(403,get("/api/incharge/students/1/history",teacher).statusCode());
        var history=get("/api/student/history",student);assertEquals(200,history.statusCode());assertEquals(2,mapper.readTree(history.body()).size());
        String challenge=tokens.generateVerificationToken("auditadmin","LOGIN_OTP",Map.of("role","ADMIN","id",1L),60000);
        assertEquals(401,get("/api/admin/students",challenge).statusCode());
        for (String route : List.of(
                "dashboard", "buses", "boarding-points", "incharges", "academic-years", "audit-logs",
                "transfers", "passes", "notifications", "payments", "profile")) {
            assertEquals(200, get("/api/admin/" + route, admin).statusCode(), route);
        }
        for (String route : List.of("dashboard", "assigned-bus", "profile", "transfers", "notifications", "academic-years")) {
            assertEquals(200, get("/api/incharge/" + route, teacher).statusCode(), route);
        }
        for (String route : List.of("dashboard", "profile", "buses", "applications", "fees", "payments", "pass", "transfers", "notifications", "academic-years")) {
            assertEquals(200, get("/api/student/" + route, student).statusCode(), route);
        }
        var facultyAdmin = get("/api/admin/faculty/overview", admin);
        assertEquals(200, facultyAdmin.statusCode());
        assertEquals(160, mapper.readTree(facultyAdmin.body()).path("options").path("buses").size());
        for (long year : List.of(1L, 2L)) {
            var facultyIncharge = get("/api/incharge/faculty/overview?academicYearId=" + year, teacher);
            assertEquals(200, facultyIncharge.statusCode());
            var options = mapper.readTree(facultyIncharge.body()).path("options");
            assertEquals(1, options.path("buses").size());
            assertEquals(160, options.path("buses").get(0).path("id").asInt());
            assertEquals(1, options.path("points").size());
            assertEquals(year == 2L, options.path("editable").asBoolean());
        }
        assertEquals(403, get("/api/admin/faculty/overview", teacher).statusCode());
    }
    @Test void adminAcademicFiltersCombineAndApplicationEditRequiresRemarks() throws Exception {
        String admin = tokens.generateToken(new com.web.sms.security.UserPrincipal(
                1L, "auditadmin", "", com.web.sms.enums.Role.ADMIN, "Audit Admin", "ACTIVE"));
        for (String section : List.of("students", "applications", "fees", "passes")) {
            var matching = get("/api/admin/" + section + "?academicYearId=1&branch=MBA&studyYear=2", admin);
            assertEquals(200, matching.statusCode(), section);
            assertFalse(mapper.readTree(matching.body()).isEmpty(), section);
            var excluded = get("/api/admin/" + section + "?academicYearId=1&branch=MBA&studyYear=4", admin);
            assertEquals(200, excluded.statusCode(), section);
            assertTrue(mapper.readTree(excluded.body()).isEmpty(), section);
        }

        long transfer = insert("""
                insert into transfer_request (created_at, requested_at, updated_at, status, academic_year_id,
                    current_bus_id, requested_boarding_point_id, requested_bus_id, student_id)
                values (now(), now(), now(), 'CANCELLED', 1, 1, 2, 2, 3)
                """);
        try {
            String endpoint = "/api/admin/transfers?academicYearId=1&status=CANCELLED&branch=MBA&studyYear=";
            var matching = get(endpoint + "2", admin);
            var excluded = get(endpoint + "4", admin);
            assertEquals(200, matching.statusCode());
            assertEquals(200, excluded.statusCode());
            assertTrue(mapper.readTree(matching.body()).valueStream().anyMatch(row -> row.path("id").asLong() == transfer));
            assertTrue(mapper.readTree(excluded.body()).valueStream().noneMatch(row -> row.path("id").asLong() == transfer));
        } finally {
            jdbc.update("delete from transfer_request where id = ?", transfer);
        }

        try (var client = java.net.http.HttpClient.newHttpClient()) {
            var request = java.net.http.HttpRequest.newBuilder(java.net.URI.create(
                    "http://127.0.0.1:" + port + "/api/admin/applications/1"))
                    .header("Authorization", "Bearer " + admin)
                    .header("Content-Type", "application/json")
                    .PUT(java.net.http.HttpRequest.BodyPublishers.ofString("""
                            {"busId":1,"boardingPointId":1,"remarks":"   "}
                            """)).build();
            var response = client.send(request, java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(400, response.statusCode());
            assertTrue(response.body().contains("Remarks are required"));
        }
    }

    @Test void adminRejectionClosesAReleasedTransferWithoutMovingTheStudent() throws Exception {
        var role = com.web.sms.enums.Role.ADMIN;
        String admin = tokens.generateToken(new com.web.sms.security.UserPrincipal(
                1L, "auditadmin", "", role, "Audit Admin", "ACTIVE"));
        String student = tokens.generateToken(new com.web.sms.security.UserPrincipal(
                8000L, "AUD08000", "", com.web.sms.enums.Role.STUDENT, "Audit Student", "ACTIVE"));
        String teacher = tokens.generateToken(new com.web.sms.security.UserPrincipal(
                159L, "AUDT159", "", com.web.sms.enums.Role.INCHARGE, "Teacher", "ACTIVE"));
        long lastNotification = jdbc.queryForObject("select coalesce(max(id), 0) from notification", Long.class);
        long id = insert("""
                insert into transfer_request (student_id, academic_year_id, current_bus_id, current_boarding_point_id,
                    requested_bus_id, requested_boarding_point_id, old_incharge_id, new_incharge_id,
                    status, old_incharge_decision_at, requested_at, created_at, updated_at)
                values (8000, 2, 160, 160, 159, 159, 160, 159, 'OLD_INCHARGE_APPROVED', now(), now(), now(), now())
                """);
        long completedId = insert("""
                insert into transfer_request (student_id, academic_year_id, current_bus_id, current_boarding_point_id,
                    requested_bus_id, requested_boarding_point_id, status, completed_at, requested_at, created_at, updated_at)
                values (7999, 2, 160, 160, 159, 159, 'TRANSFER_COMPLETED', now(), now(), now(), now())
                """);
        long secondRequestId = 0;
        try {
            String allocationSql = "select id, bus_id, boarding_point_id, status from transport_allocation where student_id=8000 and academic_year_id=2";
            String feeSql = "select id, allocation_id, total_amount, paid_amount, status from fee where student_id=8000 and academic_year_id=2";
            String passSql = "select id, allocation_id, status, revoked_at from bus_pass where student_id=8000 and academic_year_id=2";
            String vacancySql = "select id, available_seats from bus where id in (159, 160) order by id";
            var allocationsBefore = jdbc.queryForList(allocationSql);
            var feesBefore = jdbc.queryForList(feeSql);
            var passesBefore = jdbc.queryForList(passSql);
            var vacancyBefore = jdbc.queryForList(vacancySql);
            assertFalse(passesBefore.isEmpty());
            long rejectedBefore = mapper.readTree(get("/api/admin/transfers/summary", admin).body()).path("rejected").asLong();
            String path = "/api/admin/transfers/" + id + "/reject";
            var body = Map.of("remarks", "  The requested trip is unavailable.  ", "confirmation", "Reject AUD08000");
            assertEquals(403, post(path, body, student).statusCode());
            assertEquals(403, post(path, body, teacher).statusCode());
            assertEquals(400, post(path, Map.of("remarks", " ", "confirmation", "Reject AUD08000"), admin).statusCode());
            assertEquals(400, post(path, Map.of("remarks", "x".repeat(501), "confirmation", "Reject AUD08000"), admin).statusCode());
            assertEquals(400, post(path, Map.of("remarks", "Wrong roll number", "confirmation", "Reject AUD07999"), admin).statusCode());
            assertEquals(400, post("/api/admin/transfers/" + completedId + "/reject",
                    Map.of("remarks", "Already completed", "confirmation", "Reject AUD07999"), admin).statusCode());
            assertEquals("TRANSFER_COMPLETED", jdbc.queryForObject("select status from transfer_request where id=?", String.class, completedId));

            var result = post(path, body, admin);
            assertEquals(200, result.statusCode(), result.body());
            var decision = mapper.readTree(result.body());
            assertEquals("ADMIN_REJECTED", decision.path("status").asText());
            assertEquals("The requested trip is unavailable.", decision.path("remarks").asText());
            assertTrue(decision.hasNonNull("oldInchargeDecisionAt"));
            assertTrue(decision.hasNonNull("processedAt"));
            assertFalse(decision.hasNonNull("completedAt"));
            assertEquals(200, post(path, body, admin).statusCode());
            assertEquals(400, post("/api/admin/transfers/" + id + "/approve", Map.of(), admin).statusCode());
            assertEquals(400, post("/api/incharge/transfers/" + id + "/accept", Map.of(), teacher).statusCode());
            assertEquals(allocationsBefore, jdbc.queryForList(allocationSql));
            assertEquals(feesBefore, jdbc.queryForList(feeSql));
            assertEquals(passesBefore, jdbc.queryForList(passSql));
            assertEquals(vacancyBefore, jdbc.queryForList(vacancySql));
            assertEquals(1, jdbc.queryForObject(
                    "select count(*) from audit_log where entity_type='TRANSFER_REQUEST' and entity_id=? and action='ADMIN_REJECTED'",
                    Integer.class, Long.toString(id)));
            assertEquals(1, jdbc.queryForObject("""
                    select count(*) from notification where id>? and recipient_roll_number='AUD08000'
                        and title='Transfer Request Rejected' and message like '%The requested trip is unavailable.%'
                    """, Integer.class, lastNotification));
            assertEquals(rejectedBefore + 1, mapper.readTree(get("/api/admin/transfers/summary", admin).body()).path("rejected").asLong());
            var filtered = mapper.readTree(get("/api/admin/transfers?academicYearId=2&status=ADMIN_REJECTED", admin).body());
            assertTrue(filtered.valueStream().anyMatch(row -> row.path("id").asLong() == id));
            var studentDashboard = studentDashboards.dashboard(8000L).getData();
            assertEquals(false, studentDashboard.get("hasActiveTransfer"));
            assertEquals(true, studentDashboard.get("canTransfer"));
            var resubmitted = post("/api/student/transfers",
                    Map.of("reason", "Change my boarding point", "requestedBusId", 159, "requestedBoardingPointId", 159), student);
            assertEquals(200, resubmitted.statusCode(), resubmitted.body());
            secondRequestId = mapper.readTree(resubmitted.body()).path("id").asLong();
        } finally {
            jdbc.update("delete from audit_log where entity_type='TRANSFER_REQUEST' and entity_id in (?, ?)",
                    Long.toString(id), Long.toString(secondRequestId));
            jdbc.update("delete from notification where id>? and recipient_roll_number in ('AUD08000', 'AUDT159') and type='TRANSFER'", lastNotification);
            jdbc.update("delete from transfer_request where id in (?, ?, ?)", id, completedId, secondRequestId);
        }
    }

    @Test void inchargeAcademicFiltersUseHistoricalRecordsWithinTheirBus() throws Exception {
        String teacher = tokens.generateToken(new com.web.sms.security.UserPrincipal(
                160L, "AUDT160", "", com.web.sms.enums.Role.INCHARGE, "Teacher", "ACTIVE"));
        for (String section : List.of("students", "applications", "fees", "passes", "payments")) {
            boolean paged = List.of("students", "applications").contains(section);
            String studyYearParam = section.equals("students") ? "year" : "studyYear";
            String path = "/api/incharge/" + section + "?academicYearId=1&branch=MBA&unpaged=true&"
                    + studyYearParam + "=";
            var matching = get(path + "2", teacher);
            var excluded = get(path + "4", teacher);
            assertEquals(200, matching.statusCode(), section);
            assertEquals(200, excluded.statusCode(), section);
            var rows = mapper.readTree(matching.body());
            var empty = mapper.readTree(excluded.body());
            if (paged) {
                rows = rows.path("content");
                empty = empty.path("content");
            }
            assertTrue(rows.size() > 0 && rows.size() <= 13, section);
            assertTrue(empty.isArray() && empty.isEmpty(), section);
            for (var row : rows) assertEquals("2025-26", row.path("academicYear").asText(), section);
        }

        long visible = insert("""
                insert into transfer_request (created_at, requested_at, updated_at, status, academic_year_id,
                    current_bus_id, requested_boarding_point_id, requested_bus_id, student_id)
                values (now(), now(), now(), 'CANCELLED', 1, 160, 1, 1, 7999)
                """);
        long outsideAssignment = insert("""
                insert into transfer_request (created_at, requested_at, updated_at, status, academic_year_id,
                    current_bus_id, requested_boarding_point_id, requested_bus_id, student_id)
                values (now(), now(), now(), 'CANCELLED', 1, 1, 2, 2, 3)
                """);
        try {
            String path = "/api/incharge/transfers?academicYearId=1&unpaged=true&branch=MBA&studyYear=";
            var matching = get(path + "2", teacher);
            var excluded = get(path + "4", teacher);
            assertEquals(200, matching.statusCode());
            assertEquals(200, excluded.statusCode());
            var rows = mapper.readTree(matching.body()).path("content");
            assertTrue(rows.valueStream().anyMatch(row -> row.path("id").asLong() == visible));
            assertTrue(rows.valueStream().noneMatch(row -> row.path("id").asLong() == outsideAssignment));
            assertTrue(mapper.readTree(excluded.body()).path("content").isEmpty());
        } finally {
            jdbc.update("delete from transfer_request where id in (?, ?)", visible, outsideAssignment);
        }
    }

    @Test
    @org.springframework.transaction.annotation.Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    void rolloverCarriesBusAssignmentsAndKeepsGraduateHistoryAndFeesAccessible() {
        jdbc.update("update academic_year set active=false where active=true");
        var previous = new com.web.sms.entity.AcademicYear();
        previous.setYearName("2097-98");
        previous.setStartDate(java.time.LocalDate.of(2097, 6, 1));
        previous.setEndDate(java.time.LocalDate.of(2098, 5, 31));
        previous.setCreatedAt(java.time.LocalDateTime.now());
        previous.setActive(true);
        years.saveAndFlush(previous);
        jdbc.update("""
                insert into student_academic_details (student_id, academic_year_id, branch, study_year, semester, status, created_at, updated_at)
                values (7999, ?, 'MBA', 2, 4, 'ACTIVE', now(), now())
                """, previous.getId());
        jdbc.update("update student set password=? where id=7999",
                new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode("AuditGraduate@1"));

        int historicalAssignments = jdbc.queryForObject("select count(*) from bus_incharge_assignment", Integer.class);
        var request = new com.web.sms.dto.request.CreateAcademicYearRequest();
        request.setYearName("2098-99");
        request.setStartDate("2098-06-01");
        request.setEndDate("2099-05-31");
        var current = admins.createAcademicYear(request);
        years.flush();

        int expectedAssignments = jdbc.queryForObject("""
                select count(*) from bus b join incharge i on b.incharge_id=i.id
                where b.status='ACTIVE' and i.status='ACTIVE'
                """, Integer.class);
        assertEquals(160, expectedAssignments);
        assertEquals(expectedAssignments, jdbc.queryForObject("""
                select count(*) from bus_incharge_assignment where academic_year_id=? and status='ACTIVE'
                """, Integer.class, current.getId()));
        assertEquals(historicalAssignments + expectedAssignments,
                jdbc.queryForObject("select count(*) from bus_incharge_assignment", Integer.class));
        assertEquals(1, jdbc.queryForObject("select count(*) from academic_year where active=true", Integer.class));

        var login = new com.web.sms.dto.request.LoginRequest();
        login.setRollNumber("AUD07999");
        login.setPassword("AuditGraduate@1");
        assertTrue(tokens.validateToken(auth.login(login).getToken()));
        assertFalse(histories.history(7999L).isEmpty());
        assertTrue(fees.getStudentFees(7999L).stream().anyMatch(fee -> fee.getRemainingAmount() > 0));
        var dashboard = studentDashboards.dashboard(7999L).getData();
        assertEquals("GRADUATED", dashboard.get("status"));
        assertEquals(false, dashboard.get("canApply"));
        assertEquals(false, dashboard.get("canTransfer"));
        assertThrows(com.web.sms.exception.BadRequestException.class,
                () -> applicationService.submitApplication(7999L, new com.web.sms.dto.request.BusApplicationRequest()));
    }

    @Test
    @org.springframework.transaction.annotation.Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    void lateCapturedWebhookCommitsReconciliationWithoutOvercreditOrDuplicateNotifications() throws Exception {
        long feeId = jdbc.queryForObject("select id from fee where student_id=7999 and academic_year_id=1", Long.class);
        jdbc.update("update fee set paid_amount=total_amount, status='PAID' where id=?", feeId);
        long paid = jdbc.queryForObject("select paid_amount from fee where id=?", Long.class, feeId);
        String orderId = "order_audit_" + UUID.randomUUID();
        jdbc.update("""
                insert into payment (order_id,fee_id,student_id,amount,status,gateway_name,created_at,updated_at)
                values (?,?,7999,1000,'CANCELLED','RAZORPAY',now(),now())
                """, orderId, feeId);
        String payload = """
                {"event":"payment.captured","payload":{"payment":{"entity":{
                  "order_id":"%s","id":"pay_audit_capture","amount":100000,"currency":"INR",
                  "status":"captured","amount_refunded":0}}}}
                """.formatted(orderId);
        var mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(
                "isolated-test-webhook-secret".getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"));
        String signature = HexFormat.of().formatHex(mac.doFinal(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        razorpay.processWebhook(payload, signature);
        years.flush();
        long firstNotifications = jdbc.queryForObject("select count(*) from notification", Long.class);
        razorpay.processWebhook(payload, signature);
        years.flush();
        assertEquals(firstNotifications, jdbc.queryForObject("select count(*) from notification", Long.class));
        assertEquals("RECONCILIATION_REQUIRED", jdbc.queryForObject("select status from payment where order_id=?", String.class, orderId));
        assertEquals("pay_audit_capture", jdbc.queryForObject("select transaction_id from payment where order_id=?", String.class, orderId));
        assertEquals(paid, jdbc.queryForObject("select paid_amount from fee where id=?", Long.class, feeId));
    }

    private java.net.http.HttpResponse<String> get(String path,String token)throws Exception{
        long start=System.nanoTime();
        try(var client=java.net.http.HttpClient.newHttpClient()){
            var request=java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:"+port+path)).header("Authorization","Bearer "+token).timeout(java.time.Duration.ofSeconds(30)).build();
            var response=client.send(request,java.net.http.HttpResponse.BodyHandlers.ofString());
            System.out.println("HTTP_SCALE path="+path+" status="+response.statusCode()+" ms="+(System.nanoTime()-start)/1_000_000);return response;
        }
    }
    @Test void passwordOtpVerificationAndResendWorkThroughRealHttp()throws Exception{
        jdbc.update("delete from otp_challenge where purpose in (?,?)",OtpService.loginPurpose("auditadmin"),OtpService.loginPurpose("AUDT160"));
        String hash=new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode("TestLogin@1");
        jdbc.update("update admin set password=? where id=1",hash);jdbc.update("update incharge set password=? where id=160",hash);jdbc.update("update student set password=? where id=8000",hash);
        java.util.concurrent.atomic.AtomicReference<String> deliveredOtp=new java.util.concurrent.atomic.AtomicReference<>();
        org.mockito.Mockito.when(mail.sendHtml(org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.anyString())).thenAnswer(call->{
            var matcher=java.util.regex.Pattern.compile(">(\\d{6})</div>").matcher(call.getArgument(2,String.class));assertTrue(matcher.find());deliveredOtp.set(matcher.group(1));return "test-provider-message";
        });
        var student=post("/api/auth/login",Map.of("rollNumber","AUD08000","password","TestLogin@1"));assertEquals(200,student.statusCode());assertTrue(mapper.readTree(student.body()).path("token").asText().length()>20);
        for(String login:List.of("auditadmin","AUDT160")){
            var first=post("/api/auth/login",Map.of("rollNumber",login,"password","TestLogin@1"));assertEquals(200,first.statusCode());
            var challenge=mapper.readTree(first.body());assertTrue(challenge.path("otpRequired").asBoolean());
            String token=challenge.path("otpChallengeToken").asText();assertFalse(tokens.validateToken(token));
            assertEquals(429,post("/api/auth/login/resend-otp",Map.of("challengeToken",token)).statusCode());
            String purpose=OtpService.loginPurpose(login);
            jdbc.update("update otp_challenge set last_sent_at=DATE_SUB(NOW(),INTERVAL 31 SECOND) where purpose=?",purpose);
            var resend=post("/api/auth/login/resend-otp",Map.of("challengeToken",token));assertEquals(200,resend.statusCode());
            String refreshed=mapper.readTree(resend.body()).path("challengeToken").asText();assertFalse(tokens.validateToken(refreshed));
            var verified=post("/api/auth/login/verify-otp",Map.of("challengeToken",refreshed,"otp",deliveredOtp.get()));assertEquals(200,verified.statusCode());
            assertTrue(tokens.validateToken(mapper.readTree(verified.body()).path("token").asText()));
            assertEquals(400,post("/api/auth/login/verify-otp",Map.of("challengeToken",refreshed,"otp",deliveredOtp.get())).statusCode());
        }
        String email = "registration-" + java.util.UUID.randomUUID() + "@example.invalid";
        String studentId = "AUDREG" + java.util.UUID.randomUUID().toString().substring(0, 8).toUpperCase(java.util.Locale.ROOT);
        try {
            assertEquals(200, post("/api/auth/registration-otp/send", Map.of("email", email)).statusCode());
            var verified = post("/api/auth/registration-otp/verify", Map.of("email", email, "otp", deliveredOtp.get()));
            assertEquals(200, verified.statusCode());
            var emailVerification = mapper.readTree(verified.body());
            String emailToken = emailVerification.path("verificationToken").asText();
            assertEquals(1800, emailVerification.path("expiresInSeconds").asInt());
            var claims = tokens.getVerifiedClaims(emailToken, "REGISTRATION_OTP");
            long tokenLifetime = java.time.Duration.between(claims.getIssuedAt().toInstant(), claims.getExpiration().toInstant()).toSeconds();
            assertTrue(tokenLifetime >= 1800 && tokenLifetime <= 1801);
            assertEquals(400, post("/api/auth/registration-otp/verify", Map.of("email", email, "otp", deliveredOtp.get())).statusCode());
            Map<String, Object> form = Map.ofEntries(
                    Map.entry("rollNumber", studentId), Map.entry("name", "Synthetic registration"),
                    Map.entry("email", email), Map.entry("phoneNumber", "9000000010"),
                    Map.entry("parentName", "Synthetic guardian"), Map.entry("parentPhoneNumber", "9000000011"),
                    Map.entry("branch", "CSE"), Map.entry("year", 1), Map.entry("semester", 1),
                    Map.entry("dob", "2004-01-01"), Map.entry("gender", "OTHER"), Map.entry("bloodGroup", "O+"),
                    Map.entry("address", "Test address"), Map.entry("password", "TestLogin@1"),
                    Map.entry("emailVerificationToken", emailToken));
            Map<String, Object> expiredForm = new HashMap<>(form);
            expiredForm.put("emailVerificationToken",
                    tokens.generateVerificationToken(email, "REGISTRATION_OTP", Map.of("email", email), -5000));
            var expired = registerStudent(expiredForm, true);
            assertEquals(400, expired.statusCode());
            assertEquals("REGISTRATION_VERIFICATION_REQUIRED", mapper.readTree(expired.body()).path("code").asText());
            Map<String, Object> wrongEmailForm = new HashMap<>(form);
            wrongEmailForm.put("email", "different-" + email);
            var wrongEmail = registerStudent(wrongEmailForm, true);
            assertEquals(400, wrongEmail.statusCode());
            assertEquals("REGISTRATION_VERIFICATION_REQUIRED", mapper.readTree(wrongEmail.body()).path("code").asText());
            var missingCard = registerStudent(form, false);
            assertEquals(400, missingCard.statusCode());
            assertTrue(missingCard.body().contains("College ID card"));
            assertEquals(201, registerStudent(form, true).statusCode());
            assertEquals(400, registerStudent(form, true).statusCode());
            var registeredLogin = post("/api/auth/login", Map.of("rollNumber", studentId, "password", "TestLogin@1"));
            assertEquals(200, registeredLogin.statusCode());
            assertTrue(tokens.validateToken(mapper.readTree(registeredLogin.body()).path("token").asText()));
            var registrationId = jdbc.queryForObject("select id from student where student_id=?", Long.class, studentId);
            var studentToken = mapper.readTree(registeredLogin.body()).path("token").asText();
            var dashboard = mapper.readTree(get("/api/student/dashboard", studentToken).body()).path("data");
            assertTrue(dashboard.path("canApply").asBoolean());
            var request = new com.web.sms.dto.request.BusApplicationRequest();
            request.setBusId(160L);
            request.setBoardingPointId(jdbc.queryForObject("select min(id) from boarding_points where bus_id=160 and status='ACTIVE'", Long.class));
            var application = applicationService.submitApplication(registrationId, request);
            var adminToken = tokens.generateToken(new com.web.sms.security.UserPrincipal(1L,"auditadmin","",
                    com.web.sms.enums.Role.ADMIN,"Audit Admin","ACTIVE"));
            var assignedToken = tokens.generateToken(new com.web.sms.security.UserPrincipal(160L,"AUDT160","",
                    com.web.sms.enums.Role.INCHARGE,"Assigned teacher","ACTIVE"));
            var otherToken = tokens.generateToken(new com.web.sms.security.UserPrincipal(159L,"AUDT159","",
                    com.web.sms.enums.Role.INCHARGE,"Other teacher","ACTIVE"));
            String path = "/applications/" + application.getId() + "/college-id";
            var adminProof = get("/api/admin" + path, adminToken);
            assertEquals(200, adminProof.statusCode());
            assertEquals("image/png", adminProof.headers().firstValue("Content-Type").orElseThrow());
            assertTrue(adminProof.headers().firstValue("Cache-Control").orElse("").contains("no-store"));
            assertEquals(200, get("/api/incharge" + path, assignedToken).statusCode());
            assertEquals(403, get("/api/incharge" + path, otherToken).statusCode());
            assertEquals(403, get("/api/admin" + path, studentToken).statusCode());
            assertEquals(200, get("/api/incharge/applications/" + application.getId() + "/student-photo", assignedToken).statusCode());
            applicationService.approveApplication(application.getId(), "AUDT160", 160L);
            assertEquals(404, get("/api/admin" + path, adminToken).statusCode());
            assertNotNull(jdbc.queryForObject("select college_id_image from student where id=?", byte[].class, registrationId));
        } finally {
            jdbc.update("delete f from fee f join student s on s.id=f.student_id where s.student_id=?", studentId);
            jdbc.update("delete a from transport_allocation a join student s on s.id=a.student_id where s.student_id=?", studentId);
            jdbc.update("delete a from bus_application a join student s on s.id=a.student_id where s.student_id=?", studentId);
            jdbc.update("delete from notification where recipient_roll_number=?", studentId);
            jdbc.update("delete d from student_academic_details d join student s on s.id = d.student_id where s.student_id = ? and s.email = ?", studentId, email);
            jdbc.update("delete from student where student_id = ? and email = ?", studentId, email);
            jdbc.update("delete from otp_challenge where email = ?", email);
        }
    }

    private java.net.http.HttpResponse<String> registerStudent(Map<String, Object> form, boolean withCollegeId) throws Exception {
        String boundary = "btms-test-boundary";
        var bytes = new java.io.ByteArrayOutputStream();
        bytes.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"student\"\r\n"
                + "Content-Type: application/json\r\n\r\n" + mapper.writeValueAsString(form)
                + "\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"photo\"; filename=\"test.png\"\r\n"
                + "Content-Type: image/png\r\n\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", bytes);
        if (withCollegeId) {
            bytes.write(("\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"collegeId\"; filename=\"id.png\"\r\n"
                    + "Content-Type: image/png\r\n\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", bytes);
        }
        bytes.write(("\r\n--" + boundary + "--\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        try (var client = java.net.http.HttpClient.newHttpClient()) {
            var request = java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:" + port + "/api/auth/register/student"))
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .timeout(java.time.Duration.ofSeconds(30))
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofByteArray(bytes.toByteArray())).build();
            return client.send(request, java.net.http.HttpResponse.BodyHandlers.ofString());
        }
    }
    private java.net.http.HttpResponse<String> post(String path,Object body)throws Exception{
        return post(path, body, null);
    }
    private java.net.http.HttpResponse<String> post(String path, Object body, String token) throws Exception {
        try(var client=java.net.http.HttpClient.newHttpClient()){
            var request=java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:"+port+path))
                    .header("Content-Type","application/json")
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                    .timeout(java.time.Duration.ofSeconds(30));
            if (token != null) request.header("Authorization", "Bearer " + token);
            return client.send(request.build(),java.net.http.HttpResponse.BodyHandlers.ofString());
        }
    }
    private long insert(String sql){
        var key=new org.springframework.jdbc.support.GeneratedKeyHolder();
        jdbc.update(c->c.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS),key);return Objects.requireNonNull(key.getKey()).longValue();
    }
    @TestConfiguration static class Counting {
        @Bean static BeanPostProcessor counter(){return new BeanPostProcessor(){
            @Override public Object postProcessAfterInitialization(Object bean,String name){
                if(!(bean instanceof DataSource source))return bean;
                return new DelegatingDataSource(source){
                    @Override public Connection getConnection()throws SQLException{return wrap(super.getConnection());}
                    @Override public Connection getConnection(String u,String p)throws SQLException{return wrap(super.getConnection(u,p));}
                };
            }
        };}
        static Connection wrap(Connection connection){return (Connection)Proxy.newProxyInstance(Connection.class.getClassLoader(),new Class<?>[]{Connection.class},(proxy,method,args)->{
            if(method.getName().equals("prepareStatement")||method.getName().equals("createStatement"))statements.get().incrementAndGet();
            try{return method.invoke(connection,args);}catch(InvocationTargetException e){throw e.getCause();}
        });}
    }
}
