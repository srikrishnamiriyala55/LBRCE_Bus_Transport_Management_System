package com.web.sms.service;

import com.web.sms.exception.ResourceNotFoundException;
import com.web.sms.enums.Role;
import com.web.sms.security.UserPrincipal;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class ProfilePhotoService {
    private final JdbcTemplate jdbc;
    private final AuditService audit;

    public ProfilePhotoService(JdbcTemplate jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public ResponseEntity<byte[]> student(Long id) {
        return read("select photo_data from student where id=? and octet_length(photo_data)>0", id);
    }

    void storeCollegeId(Long studentId, UploadedImage image) {
        jdbc.update("update student set college_id_image=? where id=?", image.bytes(), studentId);
    }

    public ResponseEntity<byte[]> collegeIdForApplication(Long applicationId, UserPrincipal reviewer) {
        Long inchargeId = switch (reviewer.getRole()) {
            case ADMIN -> null;
            case INCHARGE -> reviewer.getId();
            default -> throw unavailable();
        };
        // Read the proof and check the current assignment in the same query.
        var response = read("""
                select s.college_id_image from bus_application a
                join student s on s.id=a.student_id
                join academic_year y on y.id=a.academic_year_id
                join bus b on b.id=a.bus_id
                where a.id=? and y.active=true and a.status in ('PENDING','UNDER_REVIEW')
                  and octet_length(s.college_id_image)>0
                  and (? is null or (b.incharge_id=? and b.status='ACTIVE' and exists (
                    select 1 from bus_incharge_assignment h
                    where h.bus_id=b.id and h.incharge_id=b.incharge_id and h.academic_year_id=y.id
                      and h.status='ACTIVE' and h.ended_at is null
                  )))
                """, applicationId, inchargeId, inchargeId);
        audit.log(reviewer.getUsername(), reviewer.getRole().name(), "STUDENT_ID_PROOF_VIEWED",
                "BUS_APPLICATION", applicationId.toString(), null, null, null);
        return response;
    }

    public ResponseEntity<byte[]> incharge(Long id) {
        return read("select photo_data from incharge where id=? and octet_length(photo_data)>0", id);
    }

    public ResponseEntity<byte[]> assignedIncharge(Long studentId) {
        return read("""
                select i.photo_data from transport_allocation a
                join academic_year y on y.id=a.academic_year_id and y.active=true
                join bus b on b.id=a.bus_id and b.status='ACTIVE'
                join incharge i on i.id=b.incharge_id and i.status='ACTIVE'
                where a.student_id=? and a.status='ACTIVE' and octet_length(i.photo_data)>0
                """, studentId);
    }

    private ResponseEntity<byte[]> read(String sql, Object... args) {
        var rows = jdbc.query(sql, (rs, row) -> rs.getBytes(1), args);
        if (rows.isEmpty()) throw unavailable();
        byte[] bytes = rows.getFirst();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(imageType(bytes)).body(bytes);
    }

    private static MediaType imageType(byte[] data) {
        if (data.length >= 3 && data[0] == (byte) 0xff && data[1] == (byte) 0xd8 && data[2] == (byte) 0xff) {
            return MediaType.IMAGE_JPEG;
        }
        if (data.length >= 8 && data[0] == (byte) 0x89 && data[1] == 'P' && data[2] == 'N' && data[3] == 'G'
                && data[4] == 13 && data[5] == 10 && data[6] == 26 && data[7] == 10) {
            return MediaType.IMAGE_PNG;
        }
        throw unavailable();
    }

    private static ResourceNotFoundException unavailable() {
        return new ResourceNotFoundException("Photo unavailable");
    }
}
