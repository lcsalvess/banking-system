package com.lcsalvess.bankingsystem.web.filter;

import com.lcsalvess.bankingsystem.context.correlation.CorrelationIdContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Assigns a correlation identifier to each HTTP request for request tracing.
 *
 * <p>
 * Reuses a valid correlation ID from the request header or generates a new UUID
 * when the header is missing or contains an invalid value. The identifier is
 * added to the response header and the logging context during request processing.
 */
@Component
public class CorrelationIdFilter extends OncePerRequestFilter {

  public static final String CORRELATION_ID_HEADER = "X-Correlation-ID";

  /**
   * Adds the correlation ID to the logging context and HTTP response.
   *
   * <p>
   * The previous logging context is restored after request processing to prevent
   * context leakage between requests handled by the same thread.
   *
   * @param request     the incoming HTTP request
   * @param response    the HTTP response to receive the correlation ID header
   * @param filterChain the filter chain to continue request processing
   * @throws ServletException if request processing fails
   * @throws IOException      if an input or output operation fails
   */
  @Override
  protected void doFilterInternal(
      @NonNull HttpServletRequest request,
      HttpServletResponse response,
      FilterChain filterChain
  ) throws ServletException, IOException {

    UUID correlationId = resolveCorrelationId(request);

    response.setHeader(CORRELATION_ID_HEADER, correlationId.toString());

    try (CorrelationIdContext.Scope ignored =
             CorrelationIdContext.open(correlationId)) {
      filterChain.doFilter(request, response);
    }
  }

  private UUID resolveCorrelationId(HttpServletRequest request) {
    String correlationId = request.getHeader(CORRELATION_ID_HEADER);

    if (correlationId == null || correlationId.isBlank()) {
      return UUID.randomUUID();
    }

    try {
      UUID uuid = UUID.fromString(correlationId);

      if (!uuid.toString().equalsIgnoreCase(correlationId)) {
        return UUID.randomUUID();
      }

      return uuid;
    } catch (IllegalArgumentException exception) {
      return UUID.randomUUID();
    }
  }
}
