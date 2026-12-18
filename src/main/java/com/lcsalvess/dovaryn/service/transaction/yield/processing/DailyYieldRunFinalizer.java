package com.lcsalvess.dovaryn.service.transaction.yield.processing;

import com.lcsalvess.dovaryn.service.audit.recording.AuditTrailRecorder;
import com.lcsalvess.dovaryn.service.transaction.yield.DailyYieldRunStatus;
import com.lcsalvess.dovaryn.service.transaction.yield.metrics.DailyYieldRunMetrics;
import com.lcsalvess.dovaryn.service.transaction.yield.metrics.YieldProcessingMetrics;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Finalizes daily yield executions by recording their outcome,
 * publishing operational metrics, and preserving processing failures.
 *
 * <p>Logging, audit recording, and metric publication are attempted
 * independently. A fatal JVM error during finalization prevents
 * subsequent steps from executing. The original processing error
 * remains primary unless finalization encounters a
 * VirtualMachineError and the original error is non-fatal.
 */
@Component
public class DailyYieldRunFinalizer {

  private static final Logger log =
      LoggerFactory.getLogger(DailyYieldRunFinalizer.class);

  private final AuditTrailRecorder auditTrailRecorder;
  private final YieldProcessingMetrics yieldProcessingMetrics;
  private final Clock clock;

  public DailyYieldRunFinalizer(
      AuditTrailRecorder auditTrailRecorder,
      YieldProcessingMetrics yieldProcessingMetrics,
      Clock clock
  ) {
    this.auditTrailRecorder = auditTrailRecorder;
    this.yieldProcessingMetrics = yieldProcessingMetrics;
    this.clock = clock;
  }

  /**
   * Finalizes a daily yield execution.
   *
   * <p>Logging, audit recording, and metric publication are attempted
   * independently, unless a fatal JVM error is raised. When processing
   * already failed, finalization failures are preserved as suppressed
   * exceptions, except when a VirtualMachineError during finalization
   * takes precedence over a non-fatal processing error.
   *
   * @param referenceDate   the execution reference date
   * @param finished        whether processing completed normally
   * @param metrics         the execution metrics accumulator
   * @param startNanos      the execution start time
   * @param processingError the original processing error, or null
   */
  void finalizeRun(
      LocalDate referenceDate,
      boolean finished,
      DailyYieldRunMetrics metrics,
      long startNanos,
      Error processingError
  ) {
    FinalizationFailureCollector failures =
        new FinalizationFailureCollector(processingError);

    DailyYieldRunStatus status;

    try {
      status = runStatus(finished, metrics);

    } catch (RuntimeException | Error ex) {
      failures.run(() -> {
        throw ex;
      });

      failures.propagateFailures();
      return;
    }

    failures.run(() -> logMetrics(referenceDate, status, metrics));

    failures.run(() -> recordRun(referenceDate, status, metrics));

    failures.run(() -> yieldProcessingMetrics.recordRun(
        status,
        Duration.ofNanos(System.nanoTime() - startNanos),
        clock.instant()
    ));

    failures.propagateFailures();
  }

  private static DailyYieldRunStatus runStatus(
      boolean finished,
      DailyYieldRunMetrics metrics
  ) {
    if (!finished) {
      return DailyYieldRunStatus.ABORTED;
    }

    return metrics.getFailed() > 0 || metrics.getUnknown() > 0
        ? DailyYieldRunStatus.COMPLETED_WITH_FAILURES
        : DailyYieldRunStatus.COMPLETED;
  }

  private void recordRun(
      LocalDate referenceDate,
      DailyYieldRunStatus status,
      DailyYieldRunMetrics metrics
  ) {
    // Avoid creating unnecessary audit records during empty startup recovery.
    // Aborted executions must always be recorded.
    if (metrics.getAttempted() == 0
        && status != DailyYieldRunStatus.ABORTED) {
      return;
    }

    auditTrailRecorder.recordYieldRun(
        referenceDate,
        status.outcome(),
        status.name()
    );
  }

  private static void logMetrics(
      LocalDate referenceDate,
      DailyYieldRunStatus status,
      DailyYieldRunMetrics metrics
  ) {
    String statusLabel =
        status.name().toLowerCase(Locale.ROOT).replace('_', ' ');

    log.info(
        "Daily yield processing {} for {}: {}",
        statusLabel,
        referenceDate,
        metrics
    );
  }
}
