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
 * <p>Finalization failures must never replace an original processing
 * error. Secondary failures are retained as suppressed exceptions.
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
   * independently, ensuring that a failure in one step does not prevent
   * the remaining finalization steps from executing. When processing
   * already failed with an Error, finalization failures are attached
   * to the original error as suppressed exceptions.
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
    DailyYieldRunStatus status;

    try {
      status = runStatus(finished, metrics);

    } catch (RuntimeException | Error ex) {
      if (processingError != null) {
        addSuppressedIfDistinct(processingError, ex);
        return;
      }

      throw ex;
    }

    FinalizationFailure finalizationFailure =
        new FinalizationFailure(processingError);

    try {
      logMetrics(referenceDate, status, metrics);

    } catch (RuntimeException ex) {
      finalizationFailure.capture(ex);

    } catch (Error ex) {
      finalizationFailure.capture(ex);
    }

    try {
      recordRun(referenceDate, status, metrics);

    } catch (RuntimeException ex) {
      finalizationFailure.capture(ex);

    } catch (Error ex) {
      finalizationFailure.capture(ex);
    }

    try {
      yieldProcessingMetrics.recordRun(
          status,
          Duration.ofNanos(System.nanoTime() - startNanos),
          clock.instant()
      );

    } catch (RuntimeException ex) {
      finalizationFailure.capture(ex);

    } catch (Error ex) {
      finalizationFailure.capture(ex);
    }

    if (!finalizationFailure.hasFailure()) {
      return;
    }

    if (processingError != null) {
      finalizationFailure.attachTo(processingError);
      return;
    }

    if (finalizationFailure.error() != null) {
      throw finalizationFailure.error();
    }

    if (finalizationFailure.runtimeException() != null) {
      throw finalizationFailure.runtimeException();
    }

    throw new IllegalStateException(
        "A finalization failure was captured without an exception."
    );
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

  /**
   * Adds a secondary failure without attempting self-suppression.
   *
   * @param primary   the original failure
   * @param secondary the additional failure
   */
  @SuppressWarnings("ReferenceEquality")
  private static void addSuppressedIfDistinct(
      Throwable primary,
      Throwable secondary
  ) {
    if (primary != secondary) {
      primary.addSuppressed(secondary);
    }
  }

  /**
   * Retains the original failure type and subsequent finalization failures.
   */
  private static final class FinalizationFailure {

    private final Error processingError;

    private Throwable primaryFailure;
    private RuntimeException primaryRuntimeException;
    private Error primaryError;

    private FinalizationFailure(Error processingError) {
      this.processingError = processingError;
    }

    private void capture(RuntimeException failure) {
      if (primaryFailure == null) {
        primaryFailure = failure;
        primaryRuntimeException = failure;
      } else {
        addSuppressedIfDistinct(primaryFailure, failure);
      }
    }

    @SuppressWarnings("ReferenceEquality")
    private void capture(Error failure) {
      // Never attach the original processing error to another failure.
      if (failure == processingError) {
        return;
      }

      if (primaryFailure == null) {
        primaryFailure = failure;
        primaryError = failure;
      } else {
        addSuppressedIfDistinct(primaryFailure, failure);
      }
    }

    private boolean hasFailure() {
      return primaryFailure != null;
    }

    private void attachTo(Error original) {
      addSuppressedIfDistinct(original, primaryFailure);
    }

    private RuntimeException runtimeException() {
      return primaryRuntimeException;
    }

    private Error error() {
      return primaryError;
    }
  }
}
