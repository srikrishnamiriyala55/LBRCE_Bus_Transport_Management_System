package com.web.sms.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;

@Component
public class PublicAuthThrottleFilter extends OncePerRequestFilter {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final int limit;
    private final AtomicLong cleaned = new AtomicLong();

    public PublicAuthThrottleFilter(JdbcTemplate jdbc, TransactionTemplate transactions,
                                    @Value("${btms.auth.requests-per-minute:180}") int limit) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        if (limit < 1 || limit == Integer.MAX_VALUE) throw new IllegalArgumentException("Invalid auth request limit");
        this.limit = limit;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getServletPath().startsWith("/api/auth/") || "OPTIONS".equals(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        long seconds = Instant.now().getEpochSecond();
        long window = seconds / 60;
        String address = request.getRemoteAddr();
        Integer hits = transactions.execute(status -> {
            jdbc.update("""
                    insert into auth_request_bucket(bucket_key,window_id,hits) values(unhex(sha2(?,256)),?,1)
                    on duplicate key update hits=least(hits+1,?)
                    """, address, window, limit + 1);
            return jdbc.queryForObject("""
                    select hits from auth_request_bucket where bucket_key=unhex(sha2(?,256)) and window_id=?
                    """, Integer.class, address, window);
        });
        long previous = cleaned.get();
        if (window > previous && cleaned.compareAndSet(previous, window)) {
            jdbc.update("delete from auth_request_bucket where window_id < ? limit 5000", window - 2);
        }
        if (hits != null && hits <= limit) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(429);
        response.setHeader("Retry-After", Long.toString(60 - seconds % 60));
        response.setContentType("application/json");
        response.getWriter().write("{\"message\":\"Too many authentication requests. Please try again shortly.\"}");
    }
}
