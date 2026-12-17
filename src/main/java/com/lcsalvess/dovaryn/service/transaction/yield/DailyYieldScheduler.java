package com.lcsalvess.dovaryn.service.transaction.yield;

import com.lcsalvess.dovaryn.context.correlation.CorrelationIdContext;
import com.lcsalvess.dovaryn.entity.account.AccountStatus;
import com.lcsalvess.dovaryn.entity.account.SavingsAccount;
import com.lcsalvess.dovaryn.exception.account.AccountIsNotActiveException;
import com.lcsalvess.dovaryn.repository.AccountRepository;
import com.lcsalvess.dovaryn.service.audit.recording.AuditTrailRecorder;
import com.lcsalvess.dovaryn.service.transaction.yield.metrics.DailyYieldRunMetrics;
import com.lcsalvess.dovaryn.service.transaction.yield.metrics.YieldProcessingMetrics;
import com.lcsalvess.dovaryn.util.time.AppTimeZone;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.CannotCreateTransactionException;

/**
 * Schedules and coordinates daily yield processing for active savings accounts.
 *
 * <p>Processes pending yield dates in bounded batches, retries transient database
 * failures, and records execution metrics and audit events.
 */
@Component
public class DailyYieldScheduler {

  private static final Logger log =
      LoggerFactory.getLogger(DailyYieldScheduler.class);

  private static final int BATCH_SIZE = 100;
  private static final int MAX_ATTEMPTS = 3;
  private static final long RETRY_DELAY_MILLIS = 200;

  private final AccountRepository accountRepository;
  private final DailyYieldService dailyYieldService;
  private final AuditTrailRecorder auditTrailRecorder;
  private final Clock clock;
  private final YieldProcessingMetrics yieldProcessingMetrics;

  public DailyYieldScheduler(
      AccountRepository accountRepository,
      DailyYieldService dailyYieldService,
      AuditTrailRecorder auditTrailRecorder,
      Clock clock,
      YieldProcessingMetrics yieldProcessingMetrics
  ) {
    this.accountRepository = accountRepository;
    this.dailyYieldService = dailyYieldService;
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

            processAccountYields(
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
          logMetrics(referenceDate, aborted, metrics);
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

  private void processAccountYields(
      SavingsAccount account,
      LocalDate referenceDate,
      DailyYieldRunMetrics metrics
  ) throws InterruptedException {

    LocalDate processingDate =
        account.getLastYieldProcessedDate().plusDays(1);

    while (!processingDate.isAfter(referenceDate)) {
      metrics.incrementAttempted();
      yieldProcessingMetrics.recordAttemptedPeriod();

      try {
        DailyYieldProcessingResult result =
            processWithRetry(account, processingDate, metrics);

        if (metrics.registerResult(result)) {
          yieldProcessingMetrics.recordPeriodResult(result);
        } else {
          yieldProcessingMetrics.recordUnknownPeriod();
        }

      } catch (AccountIsNotActiveException ex) {
        metrics.incrementSkipped();
        yieldProcessingMetrics.recordSkippedAccount();

        log.info(
            "Daily yield recovery stopped for inactive "
                + "savings account accountId={} on {}.",
            account.getId(),
            processingDate
        );

        break;

      } catch (RuntimeException ex) {
        metrics.incrementFailed();
        yieldProcessingMetrics.recordFailedPeriod();

        log.error(
            "Daily yield recovery stopped for savings account "
                + "accountId={} on {}. The date remains pending. "
                + "exceptionType={}",
            account.getId(),
            processingDate,
            ex.getClass().getSimpleName()
        );

        break;
      }

      processingDate = processingDate.plusDays(1);
    }
  }

  private DailyYieldProcessingResult processWithRetry(
      SavingsAccount account,
      LocalDate referenceDate,
      DailyYieldRunMetrics metrics
  ) throws InterruptedException {

    for (int attempt = 1; attempt < MAX_ATTEMPTS; attempt++) {
      try {
        return dailyYieldService.processDailyYieldForDate(
            account.getAccountNumber(),
            account.getDigit(),
            referenceDate
        );

      } catch (TransientDataAccessException
               | DataAccessResourceFailureException
               | CannotCreateTransactionException ex) {

        log.warn(
            "Failed to process daily yield for accountId={} "
                + "on {}. Attempt {}/{}. A retry will be performed. "
                + "exceptionType={}",
            account.getId(),
            referenceDate,
            attempt,
            MAX_ATTEMPTS,
            ex.getClass().getSimpleName()
        );

        Thread.sleep(RETRY_DELAY_MILLIS * attempt);

        metrics.incrementRetries();
        yieldProcessingMetrics.recordRetry();
      }
    }

    // Final attempt: if it fails, the exception is propagated.
    return dailyYieldService.processDailyYieldForDate(
        account.getAccountNumber(),
        account.getDigit(),
        referenceDate
    );
  }

  private void logMetrics(
      LocalDate referenceDate,
      boolean aborted,
      DailyYieldRunMetrics metrics
  ) {
    String status = aborted
        ? "aborted"
        : metrics.getFailed() > 0 || metrics.getUnknown() > 0
        ? "completed with failures"
        : "completed";

    log.info(
        "Daily yield processing {} for {}: {}",
        status,
        referenceDate,
        metrics
    );
  }
}
