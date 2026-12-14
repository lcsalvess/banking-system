package com.lcsalvess.dovaryn.service.audit.recording;

import com.github.benmanes.caffeine.cache.Ticker;
import com.lcsalvess.dovaryn.entity.audit.AuditOutcome;
import com.lcsalvess.dovaryn.entity.user.User;
import com.lcsalvess.dovaryn.exception.security.RateLimitScope;
import com.lcsalvess.dovaryn.service.audit.AuditService;
import com.lcsalvess.dovaryn.service.audit.recording.deduplication.AuditEventDeduplicationKeyFactory;
import com.lcsalvess.dovaryn.service.audit.recording.deduplication.AuditEventDeduplicator;
import com.lcsalvess.dovaryn.service.audit.recording.event.AuditEventFactory;
import com.lcsalvess.dovaryn.service.audit.recording.event.DetachedAuditRecord;
import com.lcsalvess.dovaryn.service.audit.recording.policy.AuditHttpOutcomePolicy;
import com.lcsalvess.dovaryn.service.audit.recording.pseudonymization.AuditUsernamePseudonymizer;
import com.lcsalvess.dovaryn.service.audit.recording.pseudonymization.BestEffortAuditUsernamePseudonymizer;
import com.lcsalvess.dovaryn.service.audit.recording.writing.AuditEventWriter;
import io.micrometer.core.instrument.MeterRegistry;
import java.net.InetAddress;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Entry point for security and failure events recorded in the audit trail.
 *
 * <p>Unlike business events, which are recorded in the operation's
 * transaction, writes performed here are best-effort. If an audit event
 * cannot be written, the original request failure must not be masked.
 *
 * <p>This class only orchestrates the flow. Building records,
 * pseudonymizing attempted usernames, suppressing repeated events and
 * resilient persistence are delegated to separate collaborators.
 *
 * <p>This component must never be called from within an active transaction
 * (see {@link AuditService#recordDetached}).
 */
@Component
public class AuditTrailRecorder {

  private final AuditEventFactory eventFactory;
  private final BestEffortAuditUsernamePseudonymizer usernamePseudonymizer;
  private final AuditEventDeduplicator deduplicator;
  private final AuditEventWriter writer;

  @Autowired
  public AuditTrailRecorder(
      AuditService auditService,
      MeterRegistry meterRegistry,
      AuditUsernamePseudonymizer usernamePseudonymizer
  ) {
    this(
        auditService,
        meterRegistry,
        Ticker.systemTicker(),
        usernamePseudonymizer
    );
  }

  public AuditTrailRecorder(
      AuditService auditService,
      MeterRegistry meterRegistry,
      Ticker ticker,
      AuditUsernamePseudonymizer usernamePseudonymizer
  ) {
    this(
        new AuditEventFactory(),
        new BestEffortAuditUsernamePseudonymizer(
            usernamePseudonymizer,
            meterRegistry
        ),
        new AuditEventDeduplicator(meterRegistry, ticker),
        new AuditEventWriter(auditService, meterRegistry, ticker)
    );
  }

  private AuditTrailRecorder(
      AuditEventFactory eventFactory,
      BestEffortAuditUsernamePseudonymizer usernamePseudonymizer,
      AuditEventDeduplicator deduplicator,
      AuditEventWriter writer
  ) {
    this.eventFactory = eventFactory;
    this.usernamePseudonymizer = usernamePseudonymizer;
    this.deduplicator = deduplicator;
    this.writer = writer;
  }

  /**
   * Records a successful login.
   *
   * @param user     the authenticated user
   * @param clientIp the client IP address associated with the login
   */
  public void recordLoginSuccess(User user, String clientIp) {
    writer.write(eventFactory.loginSuccess(
        user,
        ClientIpParser.parse(clientIp)
    ));
  }

  /**
   * Records a failed login.
   *
   * @param attemptedUsername the username supplied in the login attempt
   * @param clientIp          the client IP address associated with the login attempt
   * @param reason            the stable reason code for the failure
   */
  public void recordLoginFailure(
      String attemptedUsername,
      String clientIp,
      String reason
  ) {
    String usernamePseudonym =
        usernamePseudonymizer.pseudonymize(attemptedUsername);

    writer.write(eventFactory.loginFailure(
        usernamePseudonym,
        ClientIpParser.parse(clientIp),
        reason
    ));
  }

  /**
   * Records a rate-limit block, suppressing repeated events within the window.
   *
   * @param attemptedUsername the username supplied in the blocked attempt
   * @param clientIp          the client IP address associated with the attempt
   * @param scope             the scope used by the rate limiter
   */
  public void recordLoginBlocked(
      String attemptedUsername,
      String clientIp,
      RateLimitScope scope
  ) {
    InetAddress ipAddress = ClientIpParser.parse(clientIp);

    String usernamePseudonym =
        usernamePseudonymizer.pseudonymize(attemptedUsername);

    DetachedAuditRecord record = eventFactory.loginBlocked(
        usernamePseudonym,
        ipAddress,
        scope
    );

    String key = AuditEventDeduplicationKeyFactory.blockKey(
        usernamePseudonym,
        deduplicationIpOf(ipAddress, clientIp),
        scope
    );

    writeOnce(AuditEventDeduplicator.Category.LOGIN_BLOCK, key, record);
  }

  /**
   * Records the outcome of a daily yield run.
   *
   * @param referenceDate the date processed by the run
   * @param outcome       the outcome of the run
   * @param reason        the stable reason code, when applicable
   */
  public void recordYieldRun(
      LocalDate referenceDate,
      AuditOutcome outcome,
      String reason
  ) {
    writer.write(eventFactory.yieldRun(referenceDate, outcome, reason));
  }

  /**
   * Records the final HTTP outcome of a request.
   *
   * <p>Repeated client failures are deduplicated by actor, IP, endpoint,
   * status and reason. Successes and server errors are always attempted.
   *
   * @param actor         the authenticated user, or {@code null} for anonymous requests
   * @param method        the normalized HTTP method
   * @param path          the sanitized endpoint path
   * @param clientIp      the client IP address
   * @param httpStatus    the final HTTP response status
   * @param failureReason the stable failure reason, when available
   * @param correlationId the request correlation ID
   */
  public void recordHttpRequestCompleted(
      User actor,
      String method,
      String path,
      String clientIp,
      int httpStatus,
      String failureReason,
      UUID correlationId
  ) {
    InetAddress ipAddress = ClientIpParser.parse(clientIp);

    String reason = AuditHttpOutcomePolicy.httpReasonOf(
        httpStatus,
        failureReason
    );

    DetachedAuditRecord record = eventFactory.httpRequestCompleted(
        actor,
        method,
        path,
        ipAddress,
        httpStatus,
        reason,
        correlationId
    );

    if (!AuditHttpOutcomePolicy.isDeduplicableFailure(httpStatus)) {
      writer.write(record);
      return;
    }

    String key = AuditEventDeduplicationKeyFactory.httpFailureKey(
        actor,
        deduplicationIpOf(ipAddress, clientIp),
        method,
        path,
        httpStatus,
        reason
    );

    writeOnce(AuditEventDeduplicator.Category.HTTP_FAILURE, key, record);
  }

  /**
   * Writes the record only if its key is not already reserved. The
   * reservation is released when the write fails, so that a later attempt
   * is not suppressed by an event that was never persisted.
   *
   * @param category the deduplication category
   * @param key      the deduplication key
   * @param record   the record to write
   */
  private void writeOnce(
      AuditEventDeduplicator.Category category,
      String key,
      DetachedAuditRecord record
  ) {
    deduplicator.tryReserve(category, key).ifPresent(reservation -> {
      if (!writer.write(record)) {
        reservation.release();
      }
    });
  }

  private static String deduplicationIpOf(
      InetAddress ipAddress,
      String clientIp
  ) {
    return ipAddress != null
        ? ipAddress.getHostAddress()
        : clientIp;
  }
}
