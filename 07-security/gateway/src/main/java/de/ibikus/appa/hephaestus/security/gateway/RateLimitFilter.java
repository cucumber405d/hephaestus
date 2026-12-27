package de.ibikus.appa.hephaestus.security.gateway;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * At most so many API requests per user and minute. The minute starts with the user's first request and is counted in
 * Redis, so the limit is the same however many gateway replicas there are. The filter stands behind the authorization:
 * an anonymous call has already got its 401 and costs no counter. Not a Spring bean on purpose: Spring Boot would
 * register it a second time, outside the security chain.
 */
class RateLimitFilter extends OncePerRequestFilter {

    // tag::script[]
    /** One script, one step: a counter without an expiry, left by a crash in between, would lock the user out. */
    private static final RedisScript<Long> COUNT = RedisScript.of("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then redis.call('EXPIRE', KEYS[1], 60) end
            if count > tonumber(ARGV[1]) then return redis.call('TTL', KEYS[1]) end
            return 0
            """, Long.class);
    // end::script[]

    private final StringRedisTemplate redis;
    private final int perMinute;

    RateLimitFilter(StringRedisTemplate redis, int perMinute) {
        this.redis = redis;
        this.perMinute = perMinute;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getUserPrincipal() == null || !request.getRequestURI().startsWith("/api/");
    }

    // tag::filter[]
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var user = request.getUserPrincipal().getName();
        var waitSeconds = redis.execute(COUNT, List.of("rate:" + user), Integer.toString(perMinute));
        if (waitSeconds == 0) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(429);
        response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(Math.max(1, waitSeconds)));
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.getOutputStream()
                .write("{\"title\":\"Too many requests\",\"status\":429}".getBytes(StandardCharsets.UTF_8));
    }
    // end::filter[]
}
