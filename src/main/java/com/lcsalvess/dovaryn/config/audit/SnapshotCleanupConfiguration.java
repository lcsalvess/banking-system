package com.lcsalvess.dovaryn.config.audit;

import com.lcsalvess.dovaryn.repository.audit.AuditEventQuerySnapshotRepository;
import com.lcsalvess.dovaryn.service.audit.query.snapshot.SnapshotCleanupJob;
import com.lcsalvess.dovaryn.service.audit.query.snapshot.SnapshotCleanupOperation;
import com.lcsalvess.dovaryn.service.audit.query.snapshot.SnapshotCleanupService;
import com.lcsalvess.dovaryn.service.audit.query.snapshot.metrics.SnapshotCleanupMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configures the audit query snapshot cleanup components.
 */
@Configuration(proxyBeanMethods = false)
public class SnapshotCleanupConfiguration {

  /**
   * Creates the transactional snapshot cleanup operation.
   *
   * @param snapshotRepository the repository used to delete expired snapshots
   * @return the configured cleanup operation
   */
  @Bean
  public SnapshotCleanupOperation snapshotCleanupOperation(
      AuditEventQuerySnapshotRepository snapshotRepository
  ) {
    return SnapshotCleanupOperation.create(snapshotRepository);
  }

  /**
   * Creates the publisher for snapshot cleanup metrics.
   *
   * @param meterRegistry the registry used to publish operational metrics
   * @return the configured metrics publisher
   */
  @Bean
  public SnapshotCleanupMetrics snapshotCleanupMetrics(
      MeterRegistry meterRegistry
  ) {
    return SnapshotCleanupMetrics.create(meterRegistry);
  }

  /**
   * Creates the service responsible for coordinating cleanup executions.
   *
   * @param cleanupOperation the transactional cleanup operation
   * @param cleanupMetrics   the cleanup metrics publisher
   * @param clock            the application clock
   * @return the configured cleanup service
   */
  @Bean
  public SnapshotCleanupService snapshotCleanupService(
      SnapshotCleanupOperation cleanupOperation,
      SnapshotCleanupMetrics cleanupMetrics,
      Clock clock
  ) {
    return SnapshotCleanupService.create(
        cleanupOperation,
        cleanupMetrics,
        clock
    );
  }

  /**
   * Creates the scheduled snapshot cleanup job.
   *
   * @param cleanupService the service responsible for cleanup execution
   * @return the configured cleanup job
   */
  @Bean
  public SnapshotCleanupJob snapshotCleanupJob(
      SnapshotCleanupService cleanupService
  ) {
    return SnapshotCleanupJob.create(cleanupService);
  }
}
