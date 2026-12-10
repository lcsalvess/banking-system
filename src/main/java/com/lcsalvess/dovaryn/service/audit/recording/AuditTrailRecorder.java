package com.lcsalvess.dovaryn.service.audit.recording;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import com.lcsalvess.dovaryn.entity.audit.AuditActorType;
import com.lcsalvess.dovaryn.entity.audit.AuditEntityType;
import com.lcsalvess.dovaryn.entity.audit.AuditEventType;
import com.lcsalvess.dovaryn.entity.audit.AuditOutcome;
import com.lcsalvess.dovaryn.entity.user.User;
import com.lcsalvess.dovaryn.exception.security.RateLimitScope;
import com.lcsalvess.dovaryn.util.actor.ActorIds;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.CannotCreateTransactionException;

/**
 * Entry point for security and failure events recorded in the audit trail.
 *
 * <p>Unlike {@link AuditService#recordSuccess}, which is fail-closed and
 * participates in the operation's transaction, writes performed here are
 * best-effort: if an audit event cannot be written (for example, because
 * the database is unavailable), the original request failure must not be
 * masked. Write failures are logged using sanitized exception metadata
 * and increment the {@value #WRITE_FAILURES_METRIC} counter. Failures to
 * pseudonymize an attempted username are counted separately in
 * {@value #PSEUDONYMIZATION_FAILURES_METRIC}.
 *
 * <p>This component must never be called from within an active transaction
 * (see {@link AuditService#recordDetached}).
 */
@Component
public class AuditTrailRecorder {

  static final String WRITE_FAILURES_METRIC = "audit.detached.write.failures";
  static final String DEDUPLICATED_METRIC = "audit.detached.deduplicated";
  static final String PSEUDONYMIZATION_FAILURES_METRIC =
      "audit.detached.pseudonymization.failures";

  static final Duration BLOCKED_DEDUPLICATION_WINDOW = Duration.ofMinutes(1);
  static final long BLOCKED_DEDUPLICATION_MAX_KEYS = 10_000;

  static final Duration HTTP_FAILURE_DEDUPLICATION_WINDOW =
      Duration.ofMinutes(1);
  static final long HTTP_FAILURE_DEDUPLICATION_MAX_KEYS = 10_000;

  /**
   * After an infrastructure failure (database unavailable or timing out),
   * writes are skipped for this period so that each request does not wait
   * for its own connection timeout.
   */
  static final Duration INFRASTRUCTURE_BACKOFF = Duration.ofSeconds(5);

  private static final String BACKOFF_KEY = "audit-store-unavailable";

  private static final Logger log =
      LoggerFactory.getLogger(AuditTrailRecorder.class);

  private static final Pattern IPV4_LITERAL = Pattern.compile(
      "^(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)"
          + "(?:\\.(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}$"
  );

  private static final Pattern IPV6_LITERAL =
      Pattern.compile("[0-9A-Fa-f:.]+");

  private final AuditService auditService;
  private final AuditUsernamePseudonymizer usernamePseudonymizer;
  private final Counter writeFailures;
  private final Counter pseudonymizationFailures;
  private final Counter deduplicated;
  private final Cache<String, Object> recentBlocks;
  private final Cache<String, Object> recentHttpFailures;
  private final Cache<String, Boolean> infrastructureBackoff;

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

  /**
   * Constructor exposed for tests that need to control the deduplication clock.
   *
   * @param auditService          the service responsible for persisting detached events
   * @param meterRegistry         the registry used to record audit metrics
   * @param ticker                the ticker used by the deduplication caches
   * @param usernamePseudonymizer the service used to pseudonymize attempted usernames
   */
  public AuditTrailRecorder(
      AuditService auditService,
      MeterRegistry meterRegistry,
      Ticker ticker,
      AuditUsernamePseudonymizer usernamePseudonymizer
  ) {
    this.auditService = auditService;
    this.usernamePseudonymizer = usernamePseudonymizer;

    this.writeFailures = Counter.builder(WRITE_FAILURES_METRIC)
        .description("Audit events that could not be written")
        .register(meterRegistry);

    this.pseudonymizationFailures =
        Counter.builder(PSEUDONYMIZATION_FAILURES_METRIC)
            .description("Audit usernames that could not be pseudonymized")
            .register(meterRegistry);

    this.deduplicated = Counter.builder(DEDUPLICATED_METRIC)
        .description("Audit events skipped as repeats within the window")
        .register(meterRegistry);

    this.recentBlocks = Caffeine.newBuilder()
        .ticker(ticker)
        .expireAfterWrite(BLOCKED_DEDUPLICATION_WINDOW)
        .maximumSize(BLOCKED_DEDUPLICATION_MAX_KEYS)
        .build();

    this.recentHttpFailures = Caffeine.newBuilder()
        .ticker(ticker)
        .expireAfterWrite(HTTP_FAILURE_DEDUPLICATION_WINDOW)
        .maximumSize(HTTP_FAILURE_DEDUPLICATION_MAX_KEYS)
        .build();

    this.infrastructureBackoff = Caffeine.newBuilder()
        .ticker(ticker)
        .expireAfterWrite(INFRASTRUCTURE_BACKOFF)
        .maximumSize(1)
        .build();
  }

  /**
   * Records a successful login attempt as a detached audit event.
   *
   * @param user     the authenticated user who successfully logged in
   * @param clientIp the client IP address associated with the login attempt
   */
  public void recordLoginSuccess(User user, String clientIp) {
    write(new DetachedAuditRecord(
        AuditEventType.LOGIN_SUCCESS,
        AuditOutcome.SUCCESS,
        AuditActorType.USER,
        user.getId(),
        user.getUsername(),
        AuditEntityType.AUTHENTICATION,
        user.getUsername(),
        null,
        parseClientIp(clientIp),
        null,
        null
    ));
  }

  /**
   * Records an unsuccessful login attempt as a detached audit event.
   * The attempted username is pseudonymized before being persisted.
   *
   * @param attemptedUsername the username supplied in the login attempt
   * @param clientIp          the client IP address associated with the login attempt
   * @param reason            the reason code describing the authentication failure
   */
  public void recordLoginFailure(
      String attemptedUsername,
      String clientIp,
      String reason
  ) {
    String usernamePseudonym = safePseudonymize(attemptedUsername);

    write(new DetachedAuditRecord(
        AuditEventType.LOGIN_FAILURE,
        AuditOutcome.FAILURE,
        AuditActorType.ANONYMOUS,
        null,
        null,
        AuditEntityType.AUTHENTICATION,
        usernamePseudonym,
        reason,
        parseClientIp(clientIp),
        null,
        null
    ));
  }

  /**
   * A blocked client can generate an unlimited number of HTTP 429 responses.
   * Recording every occurrence would allow an attacker to control the size
   * of the append-only audit table. Therefore, only the first block for
   * each subject within the deduplication window is recorded.
   * The attempted username is pseudonymized before being persisted or
   * included in the deduplication key.
   *
   * @param attemptedUsername the username associated with the blocked request
   * @param clientIp          the client IP address associated with the blocked request
   * @param scope             the rate-limit scope that triggered the block
   */
  public void recordLoginBlocked(
      String attemptedUsername,
      String clientIp,
      RateLimitScope scope
  ) {
    InetAddress ipAddress = parseClientIp(clientIp);

    String deduplicationIp = ipAddress != null
        ? ipAddress.getHostAddress()
        : clientIp;

    String usernamePseudonym = safePseudonymize(attemptedUsername);

    DetachedAuditRecord record = new DetachedAuditRecord(
        AuditEventType.LOGIN_BLOCKED,
        AuditOutcome.DENIED,
        AuditActorType.ANONYMOUS,
        null,
        null,
        AuditEntityType.AUTHENTICATION,
        usernamePseudonym,
        "RATE_LIMIT_" + scope.name(),
        ipAddress,
        429,
        null
    );

    String key = blockKey(
        usernamePseudonym,
        deduplicationIp,
        scope
    );

    Object reservationToken = new Object();

    if (recentBlocks.asMap().putIfAbsent(
        key,
        reservationToken
    ) != null) {
      deduplicated.increment();
      return;
    }

    if (!write(record)) {
      recentBlocks.asMap().remove(key, reservationToken);
    }
  }

  /**
   * Records the outcome of one daily yield run. The run has no authenticated
   * user, so the actor is SYSTEM. Best-effort like the other detached events:
   * the run never depends on this write. Must be called outside a transaction.
   *
   * @param referenceDate the date for which the yield run was executed
   * @param outcome       the outcome of the yield run
   * @param reason        the reason code describing the outcome, or {@code null}
   *                      when no additional reason is required
   */
  public void recordYieldRun(
      LocalDate referenceDate,
      AuditOutcome outcome,
      String reason
  ) {
    write(new DetachedAuditRecord(
        AuditEventType.YIELD_RUN,
        outcome,
        AuditActorType.SYSTEM,
        null,
        null,
        AuditEntityType.YIELD_RUN,
        referenceDate.toString(),
        reason,
        null,
        null,
        null
    ));
  }

  /**
   * Records the completion of an HTTP request as a detached audit event.
   *
   * <p>Client failures are deduplicated within the configured window, except
   * for HTTP 401 responses. Successful responses and server errors are
   * recorded without deduplication.
   *
   * @param actor         the authenticated user associated with the request, or
   *                      {@code null} for an anonymous request
   * @param method        the HTTP method used by the request
   * @param path          the requested endpoint path
   * @param clientIp      the client IP address associated with the request
   * @param httpStatus    the HTTP response status code
   * @param failureReason the reason code describing the failure, or
   *                      {@code null} when no specific reason is available
   * @param correlationId the correlation identifier associated with the request,
   *                      or {@code null} when unavailable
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
    InetAddress ipAddress = parseClientIp(clientIp);
    String reason = reasonForHttpStatus(httpStatus, failureReason);

    DetachedAuditRecord record = new DetachedAuditRecord(
        AuditEventType.HTTP_REQUEST_COMPLETED,
        outcomeOf(httpStatus),
        actor != null
            ? AuditActorType.USER
            : AuditActorType.ANONYMOUS,
        actor != null ? actor.getId() : null,
        actor != null ? actor.getUsername() : null,
        AuditEntityType.ENDPOINT,
        method + " " + path,
        reason,
        ipAddress,
        httpStatus,
        correlationId
    );

    if (!isDeduplicableFailure(httpStatus)) {
      write(record);
      return;
    }

    String key = httpFailureKey(
        actor,
        ipAddress != null ? ipAddress.getHostAddress() : clientIp,
        method,
        path,
        httpStatus,
        reason
    );

    Object reservationToken = new Object();

    if (recentHttpFailures.asMap().putIfAbsent(
        key,
        reservationToken
    ) != null) {
      deduplicated.increment();
      return;
    }

    if (!write(record)) {
      recentHttpFailures.asMap().remove(key, reservationToken);
    }
  }

  /**
   * Pseudonymizes the attempted username without ever propagating a failure.
   * Audit recording is best-effort and must not change the login response.
   * If pseudonymization fails, the event is still recorded with the
   * {@code UNKNOWN} entity identifier, so it keeps its place in the trail
   * but loses username correlation.
   *
   * <p>The failure is counted in {@value #PSEUDONYMIZATION_FAILURES_METRIC},
   * not in the write failures metric, because the audit store itself is
   * not affected. Only a fixed message is logged: the exception chain is
   * omitted on purpose because it could expose details about the secret key.
   */
  private String safePseudonymize(String attemptedUsername) {
    try {
      return usernamePseudonymizer.pseudonymize(attemptedUsername);
    } catch (RuntimeException exception) {
      pseudonymizationFailures.increment();
      log.error("Could not pseudonymize the attempted username for audit");
      return DetachedAuditRecord.UNKNOWN_ENTITY_ID;
    }
  }

  /**
   * Client errors can be produced at will, and the audit table is
   * append-only. Only the first occurrence of the same failure (actor, IP,
   * endpoint, status, reason) within the window is recorded.
   *
   * <p>401 is excluded: it is only recorded for the login endpoint, where
   * failed attempts are already bounded by the rate limiter and each one
   * has its own LOGIN_FAILURE event. Successes and server errors are
   * never deduplicated.
   */
  private static boolean isDeduplicableFailure(int httpStatus) {
    return httpStatus >= 400
        && httpStatus < 500
        && httpStatus != 401;
  }

  private static String deduplicationSubject(User actor) {
    if (actor == null) {
      return "anonymous";
    }

    Long id = actor.getId();

    // Best-effort path: an actor without a valid ID must not make
    // deduplication throw and mask the original request failure.
    return id != null && id > 0
        ? ActorIds.forUser(id)
        : "unknown";
  }

  private static String httpFailureKey(
      User actor,
      String clientIp,
      String method,
      String path,
      int httpStatus,
      String reason
  ) {
    String subject = deduplicationSubject(actor);

    return String.join(
        "|",
        subject,
        String.valueOf(clientIp),
        method,
        path,
        String.valueOf(httpStatus),
        reason
    );
  }

  private static String blockKey(
      String usernamePseudonym,
      String clientIp,
      RateLimitScope scope
  ) {
    return switch (scope) {
      case CLIENT_IP -> scope + "|" + clientIp;
      case USERNAME -> scope + "|" + usernamePseudonym;
      case USERNAME_AND_IP, USER_ID -> scope + "|" + usernamePseudonym + "|" + clientIp;
    };
  }

  /**
   * Converts a numeric IPv4 or IPv6 literal into an InetAddress without
   * performing hostname resolution. Missing or invalid values are omitted
   * from the audit record.
   */
  private static InetAddress parseClientIp(String clientIp) {
    if (clientIp == null || clientIp.isBlank()) {
      return null;
    }

    try {
      if (IPV4_LITERAL.matcher(clientIp).matches()) {
        String[] octets = clientIp.split("\\.", -1);
        byte[] address = new byte[4];

        for (int i = 0; i < octets.length; i++) {
          address[i] = (byte) Integer.parseInt(octets[i]);
        }

        return InetAddress.getByAddress(address);
      }

      if (clientIp.indexOf(':') >= 0
          && IPV6_LITERAL.matcher(clientIp).matches()) {
        return InetAddress.getByName(clientIp);
      }
    } catch (UnknownHostException ignored) {
      log.debug("Ignoring invalid IP address in audit event");
      return null;
    }

    log.debug("Ignoring non-literal IP address in audit event");
    return null;
  }

  private boolean write(DetachedAuditRecord record) {
    if (infrastructureBackoff.getIfPresent(BACKOFF_KEY) != null) {
      writeFailures.increment();

      log.debug(
          "Skipping audit event while the audit store is unavailable: "
              + "eventType={}, outcome={}",
          record.eventType(),
          record.outcome()
      );

      return false;
    }

    try {
      auditService.recordDetached(record);
      return true;
    } catch (RuntimeException exception) {
      writeFailures.increment();

      if (isInfrastructureFailure(exception)) {
        infrastructureBackoff.put(BACKOFF_KEY, Boolean.TRUE);
      }

      log.error(
          "Could not record audit event: eventType={}, outcome={}, "
              + "exceptionType={}",
          record.eventType(),
          record.outcome(),
          exception.getClass().getSimpleName()
      );

      return false;
    }
  }

  /**
   * Only infrastructure failures start the backoff. A failure caused by
   * the record itself must never suspend auditing of other requests.
   */
  private static boolean isInfrastructureFailure(
      RuntimeException exception
  ) {
    return exception instanceof DataAccessResourceFailureException
        || exception instanceof CannotCreateTransactionException
        || exception instanceof QueryTimeoutException;
  }

  private static AuditOutcome outcomeOf(int httpStatus) {
    if (httpStatus >= 200 && httpStatus < 400) {
      return AuditOutcome.SUCCESS;
    }

    if (httpStatus == 401
        || httpStatus == 403
        || httpStatus == 429) {
      return AuditOutcome.DENIED;
    }

    return AuditOutcome.FAILURE;
  }

  private static String reasonForHttpStatus(
      int httpStatus,
      String failureReason
  ) {
    if (httpStatus >= 200 && httpStatus < 400) {
      return null;
    }

    if (failureReason != null && !failureReason.isBlank()) {
      return failureReason;
    }

    return switch (httpStatus) {
      case 401 -> "UNAUTHORIZED";
      case 403 -> "FORBIDDEN";
      case 429 -> "RATE_LIMIT_EXCEEDED";
      default -> {
        if (httpStatus >= 500) {
          yield "HTTP_SERVER_ERROR";
        }

        if (httpStatus >= 400) {
          yield "HTTP_CLIENT_ERROR";
        }

        yield "HTTP_UNEXPECTED_STATUS";
      }
    };
  }
}
