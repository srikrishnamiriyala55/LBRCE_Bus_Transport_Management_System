package com.web.sms.security;

import com.web.sms.enums.Role;
import java.util.Locale;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final JdbcTemplate jdbc;
    public CustomUserDetailsService(JdbcTemplate jdbc) { this.jdbc=jdbc; }

    @Override
    public UserDetails loadUserByUsername(String loginId) throws UsernameNotFoundException {
        String id = loginId == null ? "" : loginId.trim();
        String upper = id.toUpperCase(Locale.ROOT);
        String lower = id.toLowerCase(Locale.ROOT);
        return jdbc.query("""
                select id, login_id, password, name, status, email, account_role from (
                    select id, student_id login_id, password, name, status, email, 'STUDENT' account_role, 1 priority
                    from student where student_id in (?, ?)
                    union all
                    select id, teacher_id, password, name, status, email, 'INCHARGE', 2
                    from incharge where teacher_id in (?, ?)
                    union all
                    select id, admin_id, password, name, status, email, 'ADMIN', 3
                    from admin where admin_id in (?, ?)
                ) accounts order by priority, id limit 1
                """, (rs, row) -> new UserPrincipal(rs.getLong(1), rs.getString(2), rs.getString(3),
                Role.valueOf(rs.getString(7)), rs.getString(4), rs.getString(5), rs.getString(6)),
                id, upper, id, upper, id, lower).stream().findFirst()
                .orElseThrow(() -> new UsernameNotFoundException("Account not found"));
    }
    public UserPrincipal loadUser(String loginId,Role role) {
        var found=find(loginId,role);if(found==null)throw new UsernameNotFoundException("Account not found");return found;
    }
    private UserPrincipal find(String loginId,Role role) {
        if(loginId==null||loginId.isBlank())return null;
        String column=role==Role.STUDENT?"student_id":role==Role.INCHARGE?"teacher_id":"admin_id";
        String id=loginId.trim(),normalized=role==Role.ADMIN?id.toLowerCase(java.util.Locale.ROOT):id.toUpperCase(java.util.Locale.ROOT);
        return jdbc.query("select id,"+column+",name,status,email from "+table(role)+" where "+column+" in (?,?)",
            (rs,n)->new UserPrincipal(rs.getLong(1),rs.getString(2),null,role,rs.getString(3),rs.getString(4),rs.getString(5)),id,normalized).stream().findFirst().orElse(null);
    }
    private String table(Role role){return switch(role){case STUDENT->"student";case INCHARGE->"incharge";case ADMIN->"admin";};}
}
