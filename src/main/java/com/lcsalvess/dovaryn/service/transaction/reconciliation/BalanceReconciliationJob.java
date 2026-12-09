package com.lcsalvess.dovaryn.service.transaction.reconciliation;

import com.lcsalvess.dovaryn.repository.TransactionRepository;
import com.lcsalvess.dovaryn.repository.projection.BalanceChainBreak;
import com.lcsalvess.dovaryn.repository.projection.BalanceMismatch;
import com.lcsalvess.dovaryn.util.time.AppTimeZone;
import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Checks the consistency of account balances and the historical transaction balance chain.
 *
 * <p>Detects discrepancies between the current account balance and the latest
 * {@code balance_after} value, as well as breaks in the historical balance sequence.
 * This job reports detected inconsistencies only and never corrects account balances
 * automatically.
 *
 * <p>Exposes reconciliation metrics through Micrometer, including execution outcomes,
 * execution duration, detected discrepancies, and the number of affected accounts and
 * the completion time reported by the most recent successful run.
 */
@Component
public class BalanceReconciliationJob {

  static final String RUNS_METRIC = "balance.reconciliation.runs";
  static final String DISCREPANCIES_METRIC = "balance.reconciliation.discrepancies";
  static final String DURATION_METRIC = "balance.reconciliation.duration";
  static final String LAST_SUCCESSFUL_RUN_AFFECTED_ACCOUNTS_METRIC =
      "balance.reconciliation.last.successful.run.affected.accounts";
  static final String LAST_SUCCESSFUL_RUN_TIMESTAMP_METRIC =
      "balance.reconciliation.last.successful.run.timestamp";

  private static final Logger log =
      LoggerFactory.getLogger(BalanceReconciliationJob.class);

  private final TransactionRepository transactionRepository;
  private final Clock clock;
  private final Counter successfulRuns;
  private final Counter failedRuns;
  private final Counter balanceMismatches;
  private final Counter transactionChainBreaks;
  private final Timer reconciliationDuration;

  private final AtomicInteger lastSuccessfulRunAffectedAccounts =
      new AtomicInteger();

  // Zero until the first successful run after startup.
  private final AtomicLong lastSuccessfulRunEpochSeconds =
      new AtomicLong();

  public BalanceReconciliationJob(
      TransactionRepository transactionRepository,
      MeterRegistry meterRegistry
  ) {
    this.transactionRepository = transactionRepository;
    this.clock = meterRegistry.config().clock();

    this.successfulRuns = Counter.builder(RUNS_METRIC)
        .description("Balance reconciliation executions by outcome")
        .tag("outcome", "success")
        .register(meterRegistry);

    this.failedRuns = Counter.builder(RUNS_METRIC)
        .description("Balance reconciliation executions by outcome")
        .tag("outcome", "failure")
        .register(meterRegistry);

    this.balanceMismatches = Counter.builder(DISCREPANCIES_METRIC)
        .description("Account discrepancy findings detected by balance reconciliation")
        .tag("type", "balance_mismatch")
        .register(meterRegistry);

    this.transactionChainBreaks = Counter.builder(DISCREPANCIES_METRIC)
        .description("Account discrepancy findings detected by balance reconciliation")
        .tag("type", "transaction_chain_break")
        .register(meterRegistry);

    this.reconciliationDuration = Timer.builder(DURATION_METRIC)
        .description("Balance reconciliation execution duration")
        .register(meterRegistry);

    Gauge.builder(
            LAST_SUCCESSFUL_RUN_AFFECTED_ACCOUNTS_METRIC,
            lastSuccessfulRunAffectedAccounts,
            AtomicInteger::get
        )
        .description("Affected accounts reported by the most recent successful run")
        .register(meterRegistry);

    Gauge.builder(
            LAST_SUCCESSFUL_RUN_TIMESTAMP_METRIC,
            lastSuccessfulRunEpochSeconds,
            AtomicLong::doubleValue
        )
        .baseUnit("seconds")
        .description("Unix time of the most recent successful run; 0 until the first one")
        .register(meterRegistry);
  }

  /**
   * Executes the scheduled balance reconciliation and logs unexpected failures.
   *
   * <p>Runtime exceptions are caught to prevent an execution failure from propagating
   * beyond the scheduled task.
   */
  @Scheduled(cron = "${core.transaction.reconciliation.cron}", zone = AppTimeZone.ID)
  public void run() {
    try {
      reconcile();
    } catch (RuntimeException ex) {
      log.error(
          "Scheduled balance reconciliation failed. exceptionType={}",
          ex.getClass().getSimpleName()
      );
    }
  }

  /**
   * Checks account balances against their transaction history and reports discrepancies.
   *
   * @return the number of distinct accounts with balance or transaction history discrepancies
   */
  public int reconcile() {
    try {
      return reconciliationDuration.record(this::performReconciliation);
    } catch (RuntimeException ex) {
      failedRuns.increment();
      throw ex;
    }
  }

  private int performReconciliation() {
    List<BalanceMismatch> mismatches =
        transactionRepository.findBalanceMismatches();

    List<BalanceChainBreak> chainBreaks =
        transactionRepository.findBalanceChainBreaks();

    Map<Long, BalanceMismatch> mismatchesByAccount = new TreeMap<>();
    for (BalanceMismatch mismatch : mismatches) {
      mismatchesByAccount.put(mismatch.getAccountId(), mismatch);
    }

    Map<Long, Long> firstBreakByAccount = new TreeMap<>();
    for (BalanceChainBreak chainBreak : chainBreaks) {
      firstBreakByAccount.put(
          chainBreak.getAccountId(),
          chainBreak.getTransactionId()
      );
    }

    if (mismatchesByAccount.isEmpty() && firstBreakByAccount.isEmpty()) {
      log.info("Balance reconciliation completed: no mismatches found.");

      recordSuccessfulRun(0, 0, 0);

      return 0;
    }

    Set<Long> affectedAccounts = new TreeSet<>();
    affectedAccounts.addAll(mismatchesByAccount.keySet());
    affectedAccounts.addAll(firstBreakByAccount.keySet());

    for (Long accountId : affectedAccounts) {
      BalanceMismatch mismatch = mismatchesByAccount.get(accountId);
      Long firstBreak = firstBreakByAccount.get(accountId);

      if (mismatch != null) {
        log.error(
            "Balance mismatch: accountId={}, firstChainBreakTransactionId={}",
            accountId,
            firstBreak
        );
      } else {
        log.error(
            "Balance chain break: accountId={}, firstChainBreakTransactionId={}",
            accountId,
            firstBreak
        );
      }
    }

    log.error(
        "Balance reconciliation completed with {} affected account(s).",
        affectedAccounts.size()
    );

    recordSuccessfulRun(
        mismatchesByAccount.size(),
        firstBreakByAccount.size(),
        affectedAccounts.size()
    );

    return affectedAccounts.size();
  }

  private void recordSuccessfulRun(
      int mismatchAccountCount,
      int chainBreakAccountCount,
      int affectedAccountCount
  ) {
    if (mismatchAccountCount > 0) {
      balanceMismatches.increment(mismatchAccountCount);
    }

    if (chainBreakAccountCount > 0) {
      transactionChainBreaks.increment(chainBreakAccountCount);
    }

    lastSuccessfulRunAffectedAccounts.set(affectedAccountCount);
    lastSuccessfulRunEpochSeconds.set(
        TimeUnit.MILLISECONDS.toSeconds(clock.wallTime())
    );
    successfulRuns.increment();
  }
}
