package com.lcsalvess.dovaryn.service.transaction.yield.metrics;

import com.lcsalvess.dovaryn.service.transaction.yield.DailyYieldProcessingResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Accumulates the results and counters of a single daily yield processing run.
 *
 * <p>Maintains execution-local statistics independently from the Micrometer
 * metrics published by {@code YieldProcessingMetrics}.
 */
public final class DailyYieldRunMetrics {

  private static final Logger log =
      LoggerFactory.getLogger(DailyYieldRunMetrics.class);

  private int attempted;
  private int applied;
  private int alreadyProcessed;
  private int notEligible;
  private int noYield;
  private int balanceLimitReached;
  private int unknown;
  private int skippedAccounts;
  private int failed;
  private int retries;

  /**
   * Increments the number of periods whose processing has started.
   */
  public void incrementAttempted() {
    attempted++;
  }

  /**
   * Increments the number of skipped savings accounts.
   */
  public void incrementSkipped() {
    skippedAccounts++;
  }

  /**
   * Increments the number of periods that failed during processing.
   */
  public void incrementFailed() {
    failed++;
  }

  /**
   * Increments the number of additional processing attempts.
   */
  public void incrementRetries() {
    retries++;
  }

  public int getAttempted() {
    return attempted;
  }

  public int getUnknown() {
    return unknown;
  }

  public int getFailed() {
    return failed;
  }

  /**
   * Registers the result of a daily yield processing attempt.
   *
   * @param result the processing result
   * @return true if the result was recognized, false otherwise
   */
  public boolean registerResult(DailyYieldProcessingResult result) {
    if (result == null) {
      registerUnknownResult(null);
      return false;
    }

    switch (result) {
      case APPLIED -> applied++;
      case ALREADY_PROCESSED -> alreadyProcessed++;
      case NOT_ELIGIBLE -> notEligible++;
      case NO_YIELD_AVAILABLE -> noYield++;
      case BALANCE_LIMIT_REACHED -> balanceLimitReached++;
      default -> {
        registerUnknownResult(result);
        return false;
      }
    }

    return true;
  }

  private void registerUnknownResult(DailyYieldProcessingResult result) {
    unknown++;

    log.warn(
        "Unknown daily yield processing result: {}",
        result
    );
  }

  @Override
  public String toString() {
    return String.format(
        "attempted=%d, applied=%d, alreadyProcessed=%d, "
            + "notEligible=%d, noYield=%d, "
            + "balanceLimitReached=%d, unknown=%d, "
            + "skippedAccounts=%d, failed=%d, retries=%d",
        attempted,
        applied,
        alreadyProcessed,
        notEligible,
        noYield,
        balanceLimitReached,
        unknown,
        skippedAccounts,
        failed,
        retries
    );
  }
}
