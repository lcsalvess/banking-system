package com.lcsalvess.dovaryn.web.audit;

import com.lcsalvess.dovaryn.entity.user.User;
import com.lcsalvess.dovaryn.service.audit.recording.AuditTrailRecorder;
import com.lcsalvess.dovaryn.web.audit.failure.AuditFailureReasonMapper;
import com.lcsalvess.dovaryn.web.audit.request.AuditEndpointPathSanitizer;
import com.lcsalvess.dovaryn.web.audit.request.AuditRequestAttributes;
import com.lcsalvess.dovaryn.web.audit.request.AuditRequestSelectionPolicy;
import com.lcsalvess.dovaryn.web.filter.CorrelationIdFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Records the final HTTP outcome of relevant API requests.
 *
 * <p>Business events remain recorded transactionally by AuditService.
 * This filter complements them with the actual HTTP response returned
 * by the API.
 *
 * <p>The filter only orchestrates: {@link AuditRequestSelectionPolicy}
 * decides what is recorded, {@link AuditEndpointPathSanitizer} resolves the
 * stored path and {@link AuditFailureReasonMapper} resolves the failure
 * reason.
 *
 * <p>The audit write is best-effort and must never change the original
 * HTTP response.
 */
public class AuditTrailFilter extends OncePerRequestFilter {

  private static final Logger log = LoggerFactory.getLogger(AuditTrailFilter.class);

  private static final Set<String> AUDITED_METHODS = Set.of(
      "GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "TRACE"
  );

  private final AuditTrailRecorder auditTrailRecorder;

  public AuditTrailFilter(AuditTrailRecorder auditTrailRecorder) {
    this.auditTrailRecorder = auditTrailRecorder;
  }

  @Override
  protected void doFilterInternal(
      @NonNull HttpServletRequest request,
      @NonNull HttpServletResponse response,
      @NonNull FilterChain filterChain
  ) throws ServletException, IOException {

    Throwable escaped = null;

    try {
      filterChain.doFilter(request, response);
    } catch (ServletException | IOException | RuntimeException
             | Error exception) {
      escaped = exception;
      throw exception;
    } finally {
      recordOutcome(request, response, escaped);
    }
  }

  /**
   * Runs even when the chain throws. Never propagates: the audit write
   * is best-effort and must not replace the original outcome.
   */
  private void recordOutcome(
      HttpServletRequest request,
      HttpServletResponse response,
      Throwable escaped
  ) {
    try {
      String method = methodOf(request);
      String path = AuditEndpointPathSanitizer.pathOf(request);
      int status = statusOf(response, escaped);
      User actor = authenticatedUserOf(request);

      if (!AuditRequestSelectionPolicy.shouldRecord(
          method,
          path,
          status,
          actor != null
      )) {
        return;
      }

      String failureReason = status >= 400
          ? AuditFailureReasonMapper.reasonOf(status, failureOf(request, escaped))
          : null;

      auditTrailRecorder.recordHttpRequestCompleted(
          actor,
          method,
          path,
          request.getRemoteAddr(),
          status,
          failureReason,
          correlationIdOf(response)
      );
    } catch (RuntimeException exception) {
      log.warn(
          "Could not record the HTTP outcome in the audit trail: exceptionType={}",
          exception.getClass().getSimpleName()
      );
    }
  }

  /**
   * Unknown methods are collapsed so the method cannot be used to
   * create unbounded distinct audit subjects.
   */
  private static String methodOf(HttpServletRequest request) {
    String method = request.getMethod();

    return method != null && AUDITED_METHODS.contains(method)
        ? method
        : "OTHER";
  }

  /**
   * An exception that escaped the chain has no response status yet:
   * the container will answer 500.
   */
  private static int statusOf(HttpServletResponse response, Throwable escaped) {
    return escaped != null && response.getStatus() < 400
        ? HttpServletResponse.SC_INTERNAL_SERVER_ERROR
        : response.getStatus();
  }

  private static User authenticatedUserOf(HttpServletRequest request) {
    return request.getAttribute(
        AuditRequestAttributes.AUTHENTICATED_USER
    ) instanceof User authenticatedUser
        ? authenticatedUser
        : null;
  }

  /**
   * Prefers the exception observed by Spring MVC and falls back to the one
   * that escaped the filter chain.
   */
  private static Throwable failureOf(
      HttpServletRequest request,
      Throwable escaped
  ) {
    return request.getAttribute(
        AuditRequestAttributes.FAILURE_EXCEPTION
    ) instanceof Throwable captured
        ? captured
        : escaped;
  }

  /**
   * The CorrelationIdFilter clears the MDC before this filter records.
   * The response header remains available and carries the request ID.
   */
  private static UUID correlationIdOf(HttpServletResponse response) {
    String header = response.getHeader(
        CorrelationIdFilter.CORRELATION_ID_HEADER
    );

    if (header == null) {
      return null;
    }

    try {
      return UUID.fromString(header);
    } catch (IllegalArgumentException exception) {
      return null;
    }
  }
}
