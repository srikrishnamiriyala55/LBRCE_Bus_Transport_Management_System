package com.web.sms.config;

import com.zaxxer.hikari.HikariDataSource;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.slf4j.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import javax.sql.DataSource;
import java.io.IOException;
import java.util.UUID;

/** Operational timings only: never logs tokens, bodies, email addresses or query parameters. */
@Component
public class RequestTimingFilter extends OncePerRequestFilter {
    private static final Logger log=LoggerFactory.getLogger(RequestTimingFilter.class);
    private final DataSource dataSource;private final long slowMillis;
    public RequestTimingFilter(DataSource dataSource,@Value("${btms.http.slow-request-ms:1000}") long slowMillis){this.dataSource=dataSource;this.slowMillis=slowMillis;}
    @Override protected boolean shouldNotFilter(HttpServletRequest request){return !request.getRequestURI().startsWith("/api/");}
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)throws ServletException,IOException{
        String id=UUID.randomUUID().toString();response.setHeader("X-Request-ID",id);long start=System.nanoTime();
        try{chain.doFilter(request,response);}finally{
            long ms=(System.nanoTime()-start)/1_000_000;
            if(ms>=slowMillis){
                int active=-1,waiting=-1;
                if(dataSource instanceof HikariDataSource pool && pool.getHikariPoolMXBean()!=null){active=pool.getHikariPoolMXBean().getActiveConnections();waiting=pool.getHikariPoolMXBean().getThreadsAwaitingConnection();}
                log.warn("Slow API request id={} method={} path={} status={} elapsedMs={} dbActive={} dbWaiting={}",id,request.getMethod(),request.getRequestURI(),response.getStatus(),ms,active,waiting);
            }
        }
    }
}
