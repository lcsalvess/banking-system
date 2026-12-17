package com.lcsalvess.dovaryn.service.transaction.yield.processing;

import com.lcsalvess.dovaryn.context.correlation.CorrelationIdContext;
import com.lcsalvess.dovaryn.entity.account.AccountStatus;
import com.lcsalvess.dovaryn.entity.account.SavingsAccount;
import com.lcsalvess.dovaryn.repository.AccountRepository;
import com.lcsalvess.dovaryn.service.audit.recording.AuditTrailRecorder;
import com.lcsalvess.dovaryn.service.transaction.yield.DailyYieldRunStatus;
import com.lcsalvess.dovaryn.service.transaction.yield.metrics.DailyYieldRunMetrics;
import com.lcsalvess.dovaryn.service.transaction.yield.metrics.YieldProcessingMetrics;
import com.lcsalvess.dovaryn.util.time.AppTimeZone;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Schedules and coordinates daily yield processing for active savings accounts.
 *
 * <p>Processes accounts in bounded batches and delegates account-level
 * processing to a dedicated processor. Records execution metrics and audit events.
 */
@Component
public class DailyYieldScheduler {

  private static final Logger log =
      LoggerFactory.getLogger(DailyYieldScheduler.class);

  private static final int BATCH_SIZE = 100;

  private final AccountRepository accountRepository;
  private final DailyYieldAccountProcessor accountProcessor;
  private final AuditTrailRecorder auditTrailRecorder;
  private final Clock clock;
  private final YieldProcessingMetrics yieldProcessingMetrics;

  public DailyYieldScheduler(
      AccountRepository accountRepository,
      DailyYieldAccountProcessor accountProcessor,
      AuditTrailRecorder auditTrailRecorder,
      Clock clock,
      YieldProcessingMetrics yieldProcessingMetrics
  ) {
    this.accountRepository = accountRepository;
    this.accountProcessor = accountProcessor;
    this.auditTrailRecorder = auditTrailRecorder;
    this.clock = clock;
    this.yieldProcessingMetrics = yieldProcessingMetrics;
  }

  /**
   * Processes pending yield dates for active savings accounts and records the run outcome.
   *
   * <p>Accounts are retrieved in batches using their database identifiers as pagination
   * cursors. A dedicated correlation context is maintained throughout the execution,
   * including metrics logging and audit recording.
   *
   * <p>Audit recording failures are propagated from this method. Execution
   * metrics are still recorded, even when audit recording fails. The yield processing
   * itself may already have completed before such a failure is propagated.
   */
  @Scheduled(
      cron = "${core.yield.daily.cron}",
      zone = AppTimeZone.ID
  )
  public void processDailyYields() {
    long startNanos = System.nanoTime();
    LocalDate referenceDate = LocalDate.now(clock);

    try (CorrelationIdContext.Scope ignored =
             CorrelationIdContext.open(UUID.randomUUID())) {

      long lastId = 0L;

      DailyYieldRunMetrics metrics = new DailyYieldRunMetrics();
      boolean aborted = false;

      try {
        log.info(
            "Starting daily yield processing for {}",
            referenceDate
        );

        while (true) {
          List<SavingsAccount> batch =
              accountRepository.findNextSavingsAccountsByStatus(
                  AccountStatus.ACTIVE,
                  lastId,
                  PageRequest.of(0, BATCH_SIZE)
              );

          if (batch.isEmpty()) {
            break;
          }

          for (SavingsAccount account : batch) {
            lastId = account.getId();

            accountProcessor.processAccount(
                account,
                referenceDate,
                metrics
            );
          }
        }

      } catch (InterruptedException ex) {
        Thread.currentThread().interrupt();
        aborted = true;

        log.warn(
            "Daily yield processing was interrupted after "
                + "accountId={}. exceptionType={}",
            lastId,
            ex.getClass().getSimpleName()
        );

      } catch (RuntimeException ex) {
        aborted = true;

        log.error(
            "Daily yield processing stopped while retrieving "
                + "accounts after accountId={}. exceptionType={}",
            lastId,
            ex.getClass().getSimpleName()
        );

      } finally {
        DailyYieldRunStatus status = runStatus(aborted, metrics);

        try {
          logMetrics(referenceDate, status, metrics);
          recordRun(referenceDate, status, metrics);
        } finally {
          yieldProcessingMetrics.recordRun(
              status,
              Duration.ofNanos(System.nanoTime() - startNanos),
              clock.instant()
          );
        }
      }
    }
  }

  private static DailyYieldRunStatus runStatus(
      boolean aborted,
      DailyYieldRunMetrics metrics
  ) {
    if (aborted) {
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
    // A startup recovery with nothing pending must not add a row per
    // restart to an append-only table. An aborted run is always recorded.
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

  private void logMetrics(
      LocalDate referenceDate,
      DailyYieldRunStatus status,
      DailyYieldRunMetrics metrics
  ) {
    // Derived from the enum so the log can never diverge from the audited status.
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
