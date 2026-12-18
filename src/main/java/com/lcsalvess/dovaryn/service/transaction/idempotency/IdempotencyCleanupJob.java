package com.lcsalvess.dovaryn.service.transaction.idempotency;

import com.lcsalvess.dovaryn.repository.idempotency.IdempotencyRepository;
import com.lcsalvess.dovaryn.service.transaction.idempotency.metrics.IdempotencyCleanupMetrics;
import com.lcsalvess.dovaryn.service.transaction.idempotency.metrics.IdempotencyCleanupMetrics.Outcome;
import com.lcsalvess.dovaryn.service.transaction.idempotency.metrics.IdempotencyCleanupMetrics.Trigger;
import java.time.Duration;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Periodically removes expired transaction idempotency records.
 *
 * <p>Uses a configurable retention period to prevent the idempotency
 * table from accumulating outdated records.
 */
public class IdempotencyCleanupJob {

  private static final Logger log =
      LoggerFactory.getLogger(IdempotencyCleanupJob.class);

  private final IdempotencyRepository idempotencyRepository;
  private final IdempotencyCleanupMetrics cleanupMetrics;
  private final int retentionDays;

  /**
   * Creates the cleanup job after validating the retention period.
   *
   * @param idempotencyRepository the repository used to delete expired records
   * @param cleanupMetrics        the metrics publisher for cleanup executions
   * @param retentionDays         the number of days records are retained
   * @return the configured transaction idempotency cleanup job
   * @throws IllegalArgumentException if the retention period is less than one day
   */
  public static IdempotencyCleanupJob create(
      IdempotencyRepository idempotencyRepository,
      IdempotencyCleanupMetrics cleanupMetrics,
      int retentionDays
  ) {
    if (retentionDays < 1) {
      throw new IllegalArgumentException(
          "core.transaction.idempotency.retention-days must be greater than or equal to 1."
      );
    }

    return new IdempotencyCleanupJob(
        idempotencyRepository,
        cleanupMetrics,
        retentionDays
    );
  }

  /**
   * Private constructor that only assigns the provided values.
   */
  private IdempotencyCleanupJob(
      IdempotencyRepository idempotencyRepository,
      IdempotencyCleanupMetrics cleanupMetrics,
      int retentionDays
  ) {
    this.idempotencyRepository = idempotencyRepository;
    this.cleanupMetrics = cleanupMetrics;
    this.retentionDays = retentionDays;
  }

  /**
   * Deletes expired idempotency records through the scheduled execution.
   */
  @Scheduled(
      cron = "${core.transaction.idempotency.cleanup-cron:0 30 3 * * *}",
      zone = "America/Sao_Paulo"
  )
  public void cleanUp() {
    cleanUp(Trigger.SCHEDULED);
  }

  /**
   * Deletes idempotency records older than the configured retention period.
   *
   * <p>Records the execution outcome, number of deleted records,
   * and execution duration. Metric publication failures do not affect
   * the cleanup operation or replace its original failure.
   *
   * @param trigger the mechanism that initiated the cleanup
   */
  public void cleanUp(Trigger trigger) {
    Trigger executionTrigger =
        Objects.requireNonNull(trigger, "trigger must not be null");

    long startNanos = System.nanoTime();

    int deleted;

    try {
      deleted = idempotencyRepository.deleteOlderThanDays(retentionDays);

    } catch (RuntimeException ex) {
      recordRunSafely(
          executionTrigger,
          Outcome.FAILURE,
          0,
          Duration.ofNanos(System.nanoTime() - startNanos)
      );

      throw ex;
    }

    recordRunSafely(
        executionTrigger,
        Outcome.SUCCESS,
        deleted,
        Duration.ofNanos(System.nanoTime() - startNanos)
    );

    log.info(
        "Idempotency cleanup finished: deleted={}, retentionDays={}",
        deleted,
        retentionDays
    );
  }

  private void recordRunSafely(
      Trigger trigger,
      Outcome outcome,
      int deleted,
      Duration duration
  ) {
    try {
      cleanupMetrics.recordRun(trigger, outcome, deleted, duration);

    } catch (RuntimeException ex) {
      log.warn(
          "Failed to publish idempotency cleanup metrics. exceptionType={}",
          ex.getClass().getSimpleName()
      );
    }
  }
}
