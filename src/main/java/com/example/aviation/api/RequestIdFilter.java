package com.example.aviation.api;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Gives every request an {@code X-Request-Id}: the consumer's own when well formed, a random UUID otherwise. It is
 * echoed on every response and carried by every log line written while the request is handled.
 *
 * <p>First in the chain, so the ID is set before anything logs, and on the response before any error is written. It
 * never rejects a request and never throws: an error raised here would bypass {@link ProblemDetailsAdvice}.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RequestIdFilter extends OncePerRequestFilter {

    static final String REQUEST_ID_HEADER = "X-Request-Id";

    /** The MDC key: a top-level field of every structured log line. */
    static final String REQUEST_ID_MDC_KEY = "requestId";

    /**
     * Bounded, and nothing that could forge or break a log line (CR, LF, quotes, spaces, markup). UUIDs, ULIDs and most
     * tracing IDs fit. A malformed ID is replaced, never echoed or logged.
     */
    static final String WELL_FORMED_PATTERN = "^[A-Za-z0-9._-]{1,64}$";

    private static final Pattern WELL_FORMED = Pattern.compile(WELL_FORMED_PATTERN);

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String supplied = request.getHeader(REQUEST_ID_HEADER);
        String requestId = supplied != null && WELL_FORMED.matcher(supplied).matches()
                ? supplied
                : UUID.randomUUID().toString();
        response.setHeader(REQUEST_ID_HEADER, requestId);
        MDC.put(REQUEST_ID_MDC_KEY, requestId);
        try {
            chain.doFilter(request, response);
        } finally {
            // Threads are reused (pooled carriers, or the next request on this thread): never leak the ID to them.
            MDC.remove(REQUEST_ID_MDC_KEY);
        }
    }
}
