package com.lcsalvess.dovaryn.service.audit.query.snapshot;

import com.lcsalvess.dovaryn.service.audit.query.snapshot.metrics.SnapshotCleanupMetrics;
import com.lcsalvess.dovaryn.service.audit.query.snapshot.metrics.SnapshotCleanupMetrics.Outcome;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Coordinates the cleanup of expired audit event query snapshots.
 *
 * <p>Measures execution duration, records operational metrics, and logs
 * successful cleanup executions.
 */
public class SnapshotCleanupService {

  private static final Logger log =
      LoggerFactory.getLogger(SnapshotCleanupService.class);

  private final SnapshotCleanupOperation cleanupOperation;
  private final SnapshotCleanupMetrics cleanupMetrics;
  private final Clock clock;

  /**
   * Creates the cleanup service after validating its dependencies.
   *
   * @param cleanupOperation the transactional cleanup operation
   * @param cleanupMetrics   the metrics publisher
   * @param clock            the clock used to obtain the cleanup timestamp
   * @return the configured cleanup service
   */
  public static SnapshotCleanupService create(
      SnapshotCleanupOperation cleanupOperation,
      SnapshotCleanupMetrics cleanupMetrics,
      Clock clock
  ) {
    Objects.requireNonNull(
        cleanupOperation,
        "The snapshot cleanup operation is required."
    );

    Objects.requireNonNull(
        cleanupMetrics,
        "The snapshot cleanup metrics are required."
    );

    Objects.requireNonNull(
        clock,
        "The application clock is required."
    );

    return new SnapshotCleanupService(
        cleanupOperation,
        cleanupMetrics,
        clock
    );
  }

  private SnapshotCleanupService(
      SnapshotCleanupOperation cleanupOperation,
      SnapshotCleanupMetrics cleanupMetrics,
      Clock clock
  ) {
    this.cleanupOperation = cleanupOperation;
    this.cleanupMetrics = cleanupMetrics;
    this.clock = clock;
  }

  /**
   * Executes the cleanup and records its outcome and duration.
   *
   * <p>Metric publication failures do not affect the cleanup result
   * or replace the original execution exception.
   */
  public void cleanUp() {
    long startNanos = System.nanoTime();

    Instant now;
    int deletedSnapshots;

    try {
      now = clock.instant();
      deletedSnapshots = cleanupOperation.execute(now);

    } catch (RuntimeException exception) {
      recordRunSafely(
          Outcome.FAILURE,
          0,
          Duration.ofNanos(System.nanoTime() - startNanos)
      );

      throw exception;
    }

    Duration duration =
        Duration.ofNanos(System.nanoTime() - startNanos);

    recordRunSafely(
        Outcome.SUCCESS,
        deletedSnapshots,
        duration
    );

    if (deletedSnapshots > 0) {
      log.info(
          "Audit query snapshot cleanup finished: "
              + "deletedSnapshots={}, cleanupTime={}",
          deletedSnapshots,
          now
      );
    } else {
      log.debug(
          "Audit query snapshot cleanup found nothing to delete: "
              + "cleanupTime={}",
          now
      );
    }
  }

  private void recordRunSafely(
      Outcome outcome,
      int deletedSnapshots,
      Duration duration
  ) {
    try {
      cleanupMetrics.recordRun(
          outcome,
          deletedSnapshots,
          duration
      );

    } catch (RuntimeException exception) {
      log.warn(
          "Failed to publish audit query snapshot cleanup metrics. "
              + "exceptionType={}",
          exception.getClass().getSimpleName()
      );
    }
  }
}
