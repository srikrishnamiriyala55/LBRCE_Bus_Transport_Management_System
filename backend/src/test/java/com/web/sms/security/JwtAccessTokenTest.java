package com.web.sms.security;

import com.web.sms.enums.Role;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.*;
import org.junit.jupiter.api.*;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JwtAccessTokenTest {
    private final JwtTokenProvider tokens=new JwtTokenProvider("unit-test-only-signing-key-at-least-sixty-four-characters-0123456789",60000);
    @AfterEach void clear(){SecurityContextHolder.clearContext();}
    @Test void verificationChallengesNeverAuthenticateApiRequests()throws Exception{
        var identities=mock(CustomUserDetailsService.class);
        for(String purpose:new String[]{"LOGIN_OTP","REGISTRATION_OTP"}){
            String token=tokens.generateVerificationToken("audit",purpose,Map.of("role","ADMIN","id",1L),60000);
            assertFalse(tokens.validateToken(token));
            filter(identities,token);
            assertNull(SecurityContextHolder.getContext().getAuthentication());
        }
        verifyNoInteractions(identities);
    }
    @Test void onlyEnabledIdentityMatchingSignedRoleAndIdIsAuthenticated()throws Exception{
        for(Role role:Role.values()){
            clear();var identities=mock(CustomUserDetailsService.class);
            var principal=new UserPrincipal(1L,"audit","hash",role,"Audit","ACTIVE");
            when(identities.loadUser("audit",role)).thenReturn(principal);
            String token=tokens.generateToken(principal);assertTrue(tokens.validateToken(token));filter(identities,token);
            assertEquals(principal,SecurityContextHolder.getContext().getAuthentication().getPrincipal());
            clear();when(identities.loadUser("audit",role)).thenReturn(new UserPrincipal(1L,"audit","hash",role,"Audit","INACTIVE"));
            filter(identities,token);assertNull(SecurityContextHolder.getContext().getAuthentication());
            when(identities.loadUser("audit",role)).thenReturn(new UserPrincipal(2L,"audit","hash",role,"Different account","ACTIVE"));
            filter(identities,token);assertNull(SecurityContextHolder.getContext().getAuthentication());
        }
    }
    @Test void verificationClaimsCannotOverrideTheirPurpose(){
        String token=tokens.generateVerificationToken("audit","LOGIN_OTP",Map.of("purpose","ACCESS"),60000);
        assertFalse(tokens.validateToken(token));
        assertThrows(IllegalArgumentException.class,()->tokens.getAccessClaims(token));
    }
    @Test void databaseOverloadIsReportedAsTemporaryFailureInsteadOfInvalidCredentials()throws Exception{
        var identities=mock(CustomUserDetailsService.class);
        var principal=new UserPrincipal(1L,"audit","hash",Role.ADMIN,"Audit","ACTIVE");
        when(identities.loadUser("audit",Role.ADMIN)).thenThrow(new org.springframework.dao.QueryTimeoutException("test timeout"));
        var request=mock(HttpServletRequest.class);when(request.getHeader("Authorization")).thenReturn("Bearer "+tokens.generateToken(principal));
        var response=mock(HttpServletResponse.class);when(response.getWriter()).thenReturn(new java.io.PrintWriter(new java.io.StringWriter()));
        var chain=mock(FilterChain.class);
        new JwtAuthenticationFilter(tokens,identities).doFilter(request,response,chain);
        verify(response).setStatus(503);verify(response).setHeader("Retry-After","2");verifyNoInteractions(chain);
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
    private void filter(CustomUserDetailsService identities,String token)throws Exception{
        var request=mock(HttpServletRequest.class);when(request.getHeader("Authorization")).thenReturn("Bearer "+token);
        new JwtAuthenticationFilter(tokens,identities).doFilter(request,mock(HttpServletResponse.class),mock(FilterChain.class));
    }
}
