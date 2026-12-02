package com.web.sms.security;

import com.web.sms.enums.Role;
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
        for(Role role:new Role[]{Role.STUDENT,Role.INCHARGE,Role.ADMIN}) {
            UserPrincipal found=find(loginId,role);if(found!=null)return found;
        }
        throw new UsernameNotFoundException("Account not found");
    }
    public UserPrincipal loadUser(String loginId,Role role) {
        var found=find(loginId,role);if(found==null)throw new UsernameNotFoundException("Account not found");return found;
    }
    private UserPrincipal find(String loginId,Role role) {
        if(loginId==null||loginId.isBlank())return null;
        String column=role==Role.STUDENT?"student_id":role==Role.INCHARGE?"teacher_id":"admin_id";
        String id=loginId.trim(),normalized=role==Role.ADMIN?id.toLowerCase(java.util.Locale.ROOT):id.toUpperCase(java.util.Locale.ROOT);
        return jdbc.query("select id,"+column+",password,name,status from "+table(role)+" where "+column+" in (?,?)",
            (rs,n)->new UserPrincipal(rs.getLong(1),rs.getString(2),rs.getString(3),role,rs.getString(4),rs.getString(5)),id,normalized).stream().findFirst().orElse(null);
    }
    private String table(Role role){return switch(role){case STUDENT->"student";case INCHARGE->"incharge";case ADMIN->"admin";};}
    public String email(UserPrincipal user){return jdbc.query("select email from "+table(user.getRole())+" where id=?",(rs,n)->rs.getString(1),user.getId()).stream().findFirst().orElse(null);}
}
