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
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={"server.address=127.0.0.1","spring.flyway.enabled=false","btms.seed.enabled=false","btms.mail.enabled=false","otp.enabled=true","otp.hash-secret=isolated-scale-test-otp-key-never-use-in-production-0123456789","jwt.secret=isolated-scale-test-signing-key-never-use-in-production-0123456789"})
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
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired com.web.sms.security.JwtTokenProvider tokens;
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
        assertEquals(8000L,((Number)dashboard.get("totalStudents")).longValue());assertTrue(statements.get().get()<=4);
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
            assertTrue(mapper.readTree(verified.body()).hasNonNull("verificationToken"));
            assertEquals(400, post("/api/auth/registration-otp/verify", Map.of("email", email, "otp", deliveredOtp.get())).statusCode());
            Map<String, Object> form = Map.ofEntries(
                    Map.entry("rollNumber", studentId), Map.entry("name", "Synthetic registration"),
                    Map.entry("email", email), Map.entry("phoneNumber", "9000000010"),
                    Map.entry("parentName", "Synthetic guardian"), Map.entry("parentPhoneNumber", "9000000011"),
                    Map.entry("branch", "CSE"), Map.entry("year", 1), Map.entry("semester", 1),
                    Map.entry("dob", "2004-01-01"), Map.entry("gender", "OTHER"), Map.entry("bloodGroup", "O+"),
                    Map.entry("address", "Test address"), Map.entry("password", "TestLogin@1"),
                    Map.entry("emailVerificationToken", mapper.readTree(verified.body()).path("verificationToken").asText()));
            assertEquals(201, registerStudent(form).statusCode());
            assertEquals(400, registerStudent(form).statusCode());
            var registeredLogin = post("/api/auth/login", Map.of("rollNumber", studentId, "password", "TestLogin@1"));
            assertEquals(200, registeredLogin.statusCode());
            assertTrue(tokens.validateToken(mapper.readTree(registeredLogin.body()).path("token").asText()));
        } finally {
            jdbc.update("delete d from student_academic_details d join student s on s.id = d.student_id where s.student_id = ? and s.email = ?", studentId, email);
            jdbc.update("delete from student where student_id = ? and email = ?", studentId, email);
            jdbc.update("delete from otp_challenge where email = ?", email);
        }
    }

    private java.net.http.HttpResponse<String> registerStudent(Map<String, Object> form) throws Exception {
        String boundary = "btms-test-boundary";
        var bytes = new java.io.ByteArrayOutputStream();
        bytes.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"student\"\r\n"
                + "Content-Type: application/json\r\n\r\n" + mapper.writeValueAsString(form)
                + "\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"photo\"; filename=\"test.png\"\r\n"
                + "Content-Type: image/png\r\n\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", bytes);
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
        try(var client=java.net.http.HttpClient.newHttpClient()){
            var request=java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:"+port+path)).header("Content-Type","application/json").POST(java.net.http.HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))).timeout(java.time.Duration.ofSeconds(30)).build();
            return client.send(request,java.net.http.HttpResponse.BodyHandlers.ofString());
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
