package com.lcsalvess.dovaryn.config.transaction;

import com.lcsalvess.dovaryn.repository.idempotency.IdempotencyRepository;
import com.lcsalvess.dovaryn.service.transaction.idempotency.IdempotencyCleanupJob;
import com.lcsalvess.dovaryn.service.transaction.idempotency.metrics.IdempotencyCleanupMetrics;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configures the scheduled cleanup job for transaction idempotency records.
 *
 * <p>Provides the repository, metrics publisher, and retention period required
 * to remove expired idempotency records.
 */
@Configuration(proxyBeanMethods = false)
public class IdempotencyCleanupConfiguration {

  /**
   * Creates the transaction idempotency cleanup job.
   *
   * <p>Uses the configured retention period, defaulting to seven days.
   *
   * @param idempotencyRepository the repository used to delete expired records
   * @param cleanupMetrics        the metrics publisher for cleanup executions
   * @param retentionDays         the number of days records are retained
   * @return the configured transaction idempotency cleanup job
   */
  @Bean
  public IdempotencyCleanupJob idempotencyCleanupJob(
      IdempotencyRepository idempotencyRepository,
      IdempotencyCleanupMetrics cleanupMetrics,
      @Value("${core.transaction.idempotency.retention-days:7}") int retentionDays
  ) {
    return IdempotencyCleanupJob.create(
        idempotencyRepository,
        cleanupMetrics,
        retentionDays
    );
  }
}
