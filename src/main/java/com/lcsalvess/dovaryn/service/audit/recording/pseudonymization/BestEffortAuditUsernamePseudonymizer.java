package com.lcsalvess.dovaryn.service.audit.recording.pseudonymization;

import com.lcsalvess.dovaryn.service.audit.recording.event.DetachedAuditRecord;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Pseudonymizes attempted usernames without allowing failures to affect
 * the original authentication request.
 *
 * <p>When pseudonymization fails, the audit event can still be recorded
 * with {@link DetachedAuditRecord#UNKNOWN_ENTITY_ID}. Failures are counted
 * separately from audit write failures.
 */
public final class BestEffortAuditUsernamePseudonymizer {

  static final String PSEUDONYMIZATION_FAILURES_METRIC =
      "audit.detached.pseudonymization.failures";

  private static final Logger log =
      LoggerFactory.getLogger(BestEffortAuditUsernamePseudonymizer.class);

  private final AuditUsernamePseudonymizer delegate;
  private final Counter failures;

  public BestEffortAuditUsernamePseudonymizer(
      AuditUsernamePseudonymizer delegate,
      MeterRegistry meterRegistry
  ) {
    this.delegate = delegate;

    this.failures = Counter.builder(PSEUDONYMIZATION_FAILURES_METRIC)
        .description("Audit usernames that could not be pseudonymized")
        .register(meterRegistry);
  }

  /**
   * Pseudonymizes the attempted username without propagating failures.
   *
   * @param attemptedUsername the username supplied in the login attempt
   * @return the pseudonym, or {@code UNKNOWN} when pseudonymization fails
   */
  public String pseudonymize(String attemptedUsername) {
    try {
      return delegate.pseudonymize(attemptedUsername);
    } catch (RuntimeException exception) {
      failures.increment();
      log.error("Could not pseudonymize the attempted username for audit");
      return DetachedAuditRecord.UNKNOWN_ENTITY_ID;
    }
  }
}
