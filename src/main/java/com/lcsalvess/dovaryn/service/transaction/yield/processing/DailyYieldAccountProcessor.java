package com.lcsalvess.dovaryn.service.transaction.yield.processing;

import com.lcsalvess.dovaryn.entity.account.SavingsAccount;
import com.lcsalvess.dovaryn.exception.account.AccountIsNotActiveException;
import com.lcsalvess.dovaryn.service.transaction.yield.DailyYieldProcessingResult;
import com.lcsalvess.dovaryn.service.transaction.yield.DailyYieldService;
import com.lcsalvess.dovaryn.service.transaction.yield.metrics.DailyYieldRunMetrics;
import com.lcsalvess.dovaryn.service.transaction.yield.metrics.YieldProcessingMetrics;
import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.CannotCreateTransactionException;

/**
 * Coordinates daily yield processing for an individual savings account.
 *
 * <p>Processes pending yield dates sequentially, handles transient database
 * failures through retries, and records account-level processing results.
 */
@Component
public class DailyYieldAccountProcessor {

  private static final Logger log =
      LoggerFactory.getLogger(DailyYieldAccountProcessor.class);

  private static final int MAX_ATTEMPTS = 3;
  private static final long RETRY_DELAY_MILLIS = 200;

  private final DailyYieldService dailyYieldService;
  private final YieldProcessingMetrics yieldProcessingMetrics;

  public DailyYieldAccountProcessor(
      DailyYieldService dailyYieldService,
      YieldProcessingMetrics yieldProcessingMetrics
  ) {
    this.dailyYieldService = dailyYieldService;
    this.yieldProcessingMetrics = yieldProcessingMetrics;
  }

  /**
   * Processes all pending yield dates for a savings account.
   *
   * <p>Processing stops when the account becomes inactive or when an
   * unexpected failure occurs. Pending dates are not skipped.
   *
   * @param account       the savings account to process
   * @param referenceDate the execution reference date
   * @param metrics       the current execution metrics accumulator
   * @throws InterruptedException if retry waiting is interrupted
   */
  public void processAccount(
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
}
