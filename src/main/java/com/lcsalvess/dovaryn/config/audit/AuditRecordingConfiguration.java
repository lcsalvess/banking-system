package com.lcsalvess.dovaryn.config.audit;

import com.github.benmanes.caffeine.cache.Ticker;
import com.lcsalvess.dovaryn.service.audit.AuditService;
import com.lcsalvess.dovaryn.service.audit.recording.deduplication.AuditEventDeduplicator;
import com.lcsalvess.dovaryn.service.audit.recording.event.AuditEventFactory;
import com.lcsalvess.dovaryn.service.audit.recording.pseudonymization.AuditUsernamePseudonymizer;
import com.lcsalvess.dovaryn.service.audit.recording.pseudonymization.BestEffortAuditUsernamePseudonymizer;
import com.lcsalvess.dovaryn.service.audit.recording.writing.AuditEventWriter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configures the collaborators responsible for detached audit recording.
 *
 * <p>Centralizes the construction of audit recording components so that
 * {@link com.lcsalvess.dovaryn.service.audit.recording.AuditTrailRecorder}
 * can focus exclusively on orchestrating the recording flow.
 */
@Configuration(proxyBeanMethods = false)
public class AuditRecordingConfiguration {

  /**
   * Creates the factory responsible for building detached audit records.
   *
   * @return the audit event factory
   */
  @Bean
  public AuditEventFactory auditEventFactory() {
    return new AuditEventFactory();
  }

  /**
   * Creates the best-effort username pseudonymizer.
   *
   * @param delegate      the pseudonymizer responsible for generating pseudonyms
   * @param meterRegistry the registry used to publish pseudonymization metrics
   * @return the best-effort username pseudonymizer
   */
  @Bean
  public BestEffortAuditUsernamePseudonymizer bestEffortAuditUsernamePseudonymizer(
      AuditUsernamePseudonymizer delegate,
      MeterRegistry meterRegistry
  ) {
    return new BestEffortAuditUsernamePseudonymizer(
        delegate,
        meterRegistry
    );
  }

  /**
   * Creates the deduplicator used to suppress repeated audit events.
   *
   * @param meterRegistry the registry used to publish deduplication metrics
   * @return the audit event deduplicator
   */
  @Bean
  public AuditEventDeduplicator auditEventDeduplicator(
      MeterRegistry meterRegistry
  ) {
    return new AuditEventDeduplicator(
        meterRegistry,
        Ticker.systemTicker()
    );
  }

  /**
   * Creates the writer responsible for detached audit event persistence.
   *
   * @param auditService  the service responsible for persisting audit events
   * @param meterRegistry the registry used to publish writing metrics
   * @return the audit event writer
   */
  @Bean
  public AuditEventWriter auditEventWriter(
      AuditService auditService,
      MeterRegistry meterRegistry
  ) {
    return new AuditEventWriter(
        auditService,
        meterRegistry,
        Ticker.systemTicker()
    );
  }
}
