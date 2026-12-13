package com.lcsalvess.dovaryn.service.audit.recording.writing;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import com.lcsalvess.dovaryn.service.audit.AuditService;
import com.lcsalvess.dovaryn.service.audit.recording.event.DetachedAuditRecord;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.transaction.CannotCreateTransactionException;

/**
 * Writes detached audit events on a best-effort basis.
 *
 * <p>A failed write never propagates: it is logged with sanitized exception
 * metadata and counted in {@value #WRITE_FAILURES_METRIC}. After an
 * infrastructure failure (database unavailable or timing out), writes are
 * skipped for {@link #INFRASTRUCTURE_BACKOFF} so that each request does not
 * wait for its own connection timeout.
 *
 * <p>Must never be called from within an active transaction
 * (see {@link AuditService#recordDetached}).
 */
public final class AuditEventWriter {

  static final String WRITE_FAILURES_METRIC = "audit.detached.write.failures";

  static final Duration INFRASTRUCTURE_BACKOFF = Duration.ofSeconds(5);

  private static final String BACKOFF_KEY = "audit-store-unavailable";

  private static final Logger log =
      LoggerFactory.getLogger(AuditEventWriter.class);

  private final AuditService auditService;
  private final Counter writeFailures;
  private final Cache<String, Boolean> infrastructureBackoff;

  public AuditEventWriter(
      AuditService auditService,
      MeterRegistry meterRegistry,
      Ticker ticker
  ) {
    this.auditService = auditService;

    this.writeFailures = Counter.builder(WRITE_FAILURES_METRIC)
        .description("Audit events that could not be written")
        .register(meterRegistry);

    this.infrastructureBackoff = Caffeine.newBuilder()
        .ticker(ticker)
        .expireAfterWrite(INFRASTRUCTURE_BACKOFF)
        .maximumSize(1)
        .build();
  }

  /**
   * Persists the record without ever throwing.
   *
   * @param record the event to persist
   * @return {@code true} when the event was written, {@code false} when it
   *     was skipped by the backoff or the write failed
   */
  public boolean write(DetachedAuditRecord record) {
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
}
