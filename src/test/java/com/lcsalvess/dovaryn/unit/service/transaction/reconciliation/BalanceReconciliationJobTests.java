package com.lcsalvess.dovaryn.unit.service.transaction.reconciliation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.lcsalvess.dovaryn.repository.TransactionRepository;
import com.lcsalvess.dovaryn.repository.projection.BalanceChainBreak;
import com.lcsalvess.dovaryn.repository.projection.BalanceMismatch;
import com.lcsalvess.dovaryn.service.transaction.reconciliation.BalanceReconciliationJob;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

@ExtendWith(MockitoExtension.class)
class BalanceReconciliationJobTests {

  // Metric names are duplicated on purpose: the job's constants are package-private,
  // and asserting on literals also guards the public metric contract against renames.
  private static final String RUNS_METRIC = "balance.reconciliation.runs";
  private static final String DISCREPANCIES_METRIC = "balance.reconciliation.discrepancies";
  private static final String DURATION_METRIC = "balance.reconciliation.duration";
  private static final String LAST_SUCCESSFUL_RUN_AFFECTED_ACCOUNTS_METRIC =
      "balance.reconciliation.last.successful.run.affected.accounts";
  private static final String LAST_SUCCESSFUL_RUN_TIMESTAMP_METRIC =
      "balance.reconciliation.last.successful.run.timestamp";

  @Mock
  private TransactionRepository transactionRepository;

  private MeterRegistry meterRegistry;
  private BalanceReconciliationJob job;

  private ch.qos.logback.classic.Logger jobLogger;
  private ListAppender<ILoggingEvent> logAppender;

  @BeforeEach
  void setUp() {
    meterRegistry = new SimpleMeterRegistry();
    job = new BalanceReconciliationJob(transactionRepository, meterRegistry);

    // Capture the job's log output to assert on messages and levels.
    jobLogger = (ch.qos.logback.classic.Logger)
        LoggerFactory.getLogger(BalanceReconciliationJob.class);
    logAppender = new ListAppender<>();
    logAppender.start();
    jobLogger.addAppender(logAppender);
  }

  @AfterEach
  void tearDown() {
    jobLogger.detachAppender(logAppender);
    logAppender.stop();
  }

  @Nested
  @DisplayName("reconcile() without findings")
  class ReconcileWithoutFindings {

    @Test
    @DisplayName("returns 0 and records a clean successful run")
    void returnsZeroAndRecordsSuccess() {
      when(transactionRepository.findBalanceMismatches()).thenReturn(List.of());
      when(transactionRepository.findBalanceChainBreaks()).thenReturn(List.of());

      int affected = job.reconcile();

      assertThat(affected).isZero();
      assertThat(runs("success")).isEqualTo(1.0);
      assertThat(runs("failure")).isZero();
      assertThat(discrepancies("balance_mismatch")).isZero();
      assertThat(discrepancies("transaction_chain_break")).isZero();
      assertThat(lastRunAffectedAccounts()).isZero();
      assertThat(durationCount()).isEqualTo(1L);

      assertThat(logMessages(Level.INFO))
          .containsExactly("Balance reconciliation completed: no mismatches found.");
      assertThat(logMessages(Level.ERROR)).isEmpty();
    }
  }

  @Nested
  @DisplayName("reconcile() with findings")
  class ReconcileWithFindings {

    @Test
    @DisplayName("counts only balance mismatches when there are no chain breaks")
    void onlyMismatches() {
      // Build mocks before stubbing to avoid nested when(...) calls.
      List<BalanceMismatch> mismatches = List.of(mismatch(1L), mismatch(2L));
      when(transactionRepository.findBalanceMismatches()).thenReturn(mismatches);
      when(transactionRepository.findBalanceChainBreaks()).thenReturn(List.of());

      int affected = job.reconcile();

      assertThat(affected).isEqualTo(2);
      assertThat(runs("success")).isEqualTo(1.0);
      assertThat(discrepancies("balance_mismatch")).isEqualTo(2.0);
      assertThat(discrepancies("transaction_chain_break")).isZero();
      assertThat(lastRunAffectedAccounts()).isEqualTo(2.0);

      assertThat(logMessages(Level.ERROR))
          .hasSize(3)
          .anyMatch(m -> m.startsWith("Balance mismatch: accountId=1,"))
          .anyMatch(m -> m.startsWith("Balance mismatch: accountId=2,"))
          .anyMatch(m -> m.equals(
              "Balance reconciliation completed with 2 affected account(s)."))
          .noneMatch(m -> m.startsWith("Balance chain break"));
    }

    @Test
    @DisplayName("counts only chain breaks when there are no balance mismatches")
    void onlyChainBreaks() {
      List<BalanceChainBreak> chainBreaks =
          List.of(chainBreak(3L, 300L), chainBreak(4L, 400L));
      when(transactionRepository.findBalanceMismatches()).thenReturn(List.of());
      when(transactionRepository.findBalanceChainBreaks()).thenReturn(chainBreaks);

      int affected = job.reconcile();

      assertThat(affected).isEqualTo(2);
      assertThat(runs("success")).isEqualTo(1.0);
      assertThat(discrepancies("balance_mismatch")).isZero();
      assertThat(discrepancies("transaction_chain_break")).isEqualTo(2.0);
      assertThat(lastRunAffectedAccounts()).isEqualTo(2.0);

      assertThat(logMessages(Level.ERROR))
          .hasSize(3)
          .contains(
              "Balance chain break: accountId=3, firstChainBreakTransactionId=300",
              "Balance chain break: accountId=4, firstChainBreakTransactionId=400",
              "Balance reconciliation completed with 2 affected account(s).")
          .noneMatch(m -> m.startsWith("Balance mismatch"));
    }

    @Test
    @DisplayName("deduplicates accounts that have both a mismatch and a chain break")
    void overlappingMismatchesAndChainBreaks() {
      List<BalanceMismatch> mismatches = List.of(mismatch(1L), mismatch(2L));
      List<BalanceChainBreak> chainBreaks =
          List.of(chainBreak(2L, 200L), chainBreak(3L, 300L));
      when(transactionRepository.findBalanceMismatches()).thenReturn(mismatches);
      when(transactionRepository.findBalanceChainBreaks()).thenReturn(chainBreaks);

      int affected = job.reconcile();

      // Accounts 1, 2 and 3 (account 2 appears in both result sets).
      assertThat(affected).isEqualTo(3);
      assertThat(runs("success")).isEqualTo(1.0);
      assertThat(discrepancies("balance_mismatch")).isEqualTo(2.0);
      assertThat(discrepancies("transaction_chain_break")).isEqualTo(2.0);
      assertThat(lastRunAffectedAccounts()).isEqualTo(3.0);

      assertThat(logMessages(Level.ERROR))
          .hasSize(4)
          // Account 1: mismatch without a chain break.
          .anyMatch(m -> m.startsWith("Balance mismatch: accountId=1,")
              && m.endsWith("firstChainBreakTransactionId=null"))
          // Account 2: mismatch with the chain break id attached.
          .anyMatch(m -> m.startsWith("Balance mismatch: accountId=2,")
              && m.endsWith("firstChainBreakTransactionId=200"))
          // Account 3: chain break without a mismatch.
          .contains("Balance chain break: accountId=3, firstChainBreakTransactionId=300")
          .contains("Balance reconciliation completed with 3 affected account(s).");
    }

    @Test
    @DisplayName("logs only identifiers and never balances or account numbers")
    void logsOnlyIdentifiers() {
      List<BalanceMismatch> mismatches = List.of(mismatch(1L));
      when(transactionRepository.findBalanceMismatches()).thenReturn(mismatches);
      when(transactionRepository.findBalanceChainBreaks()).thenReturn(List.of());

      job.reconcile();

      assertThat(logMessages(Level.ERROR))
          .contains("Balance mismatch: accountId=1, firstChainBreakTransactionId=null")
          .noneMatch(m -> m.contains("accountNumber")
              || m.contains("accountBalance")
              || m.contains("ledgerBalance"));
    }
  }

  @Nested
  @DisplayName("reconcile() failures")
  class ReconcileFailures {

    @Test
    @DisplayName("records a failed run and rethrows the original exception")
    void recordsFailureAndRethrows() {
      IllegalStateException failure = new IllegalStateException("database unavailable");
      when(transactionRepository.findBalanceMismatches()).thenThrow(failure);

      assertThatThrownBy(() -> job.reconcile()).isSameAs(failure);

      assertThat(runs("failure")).isEqualTo(1.0);
      assertThat(runs("success")).isZero();
      assertThat(discrepancies("balance_mismatch")).isZero();
      assertThat(discrepancies("transaction_chain_break")).isZero();
      assertThat(lastRunAffectedAccounts()).isZero();
      // The timer still records the attempt even though it failed.
      assertThat(durationCount()).isEqualTo(1L);
    }

    @Test
    @DisplayName("records a failed run and no partial results when the second query fails")
    void secondQueryFails_recordsFailureWithoutPartialAccounting() {
      // Unstubbed mock on purpose: the job fails before reading any mismatch field,
      // and strict stubs would flag a stubbed getAccountId() as unnecessary.
      List<BalanceMismatch> mismatches = List.of(mock(BalanceMismatch.class));
      IllegalStateException failure = new IllegalStateException("chain query failed");
      when(transactionRepository.findBalanceMismatches()).thenReturn(mismatches);
      when(transactionRepository.findBalanceChainBreaks()).thenThrow(failure);

      assertThatThrownBy(() -> job.reconcile()).isSameAs(failure);

      assertThat(runs("failure")).isEqualTo(1.0);
      assertThat(runs("success")).isZero();
      // The first query's findings must not be counted when the run fails.
      assertThat(discrepancies("balance_mismatch")).isZero();
      assertThat(discrepancies("transaction_chain_break")).isZero();
      assertThat(lastRunAffectedAccounts()).isZero();
      assertThat(durationCount()).isEqualTo(1L);
      assertThat(logMessages(Level.ERROR)).isEmpty();
    }

    @Test
    @DisplayName("keeps the gauge from the last successful run")
    void keepsLastSuccessfulGaugeValue() {
      List<BalanceMismatch> mismatches = List.of(mismatch(1L), mismatch(2L));
      when(transactionRepository.findBalanceMismatches())
          .thenReturn(mismatches)
          .thenThrow(new IllegalStateException("database unavailable"));
      when(transactionRepository.findBalanceChainBreaks()).thenReturn(List.of());

      assertThat(job.reconcile()).isEqualTo(2);
      assertThatThrownBy(() -> job.reconcile()).isInstanceOf(IllegalStateException.class);

      assertThat(runs("success")).isEqualTo(1.0);
      assertThat(runs("failure")).isEqualTo(1.0);
      assertThat(lastRunAffectedAccounts()).isEqualTo(2.0);
      assertThat(durationCount()).isEqualTo(2L);
    }
  }

  @Nested
  @DisplayName("last successful run timestamp")
  class LastSuccessfulRunTimestamp {

    @Test
    @DisplayName("is zero before any run")
    void zeroBeforeFirstRun() {
      assertThat(lastSuccessfulRunTimestamp()).isZero();
    }

    @Test
    @DisplayName("is set when a run succeeds")
    void setOnSuccess() {
      when(transactionRepository.findBalanceMismatches()).thenReturn(List.of());
      when(transactionRepository.findBalanceChainBreaks()).thenReturn(List.of());

      long before = Instant.now().getEpochSecond();
      job.reconcile();
      long after = Instant.now().getEpochSecond();

      assertThat(lastSuccessfulRunTimestamp())
          .isBetween((double) before, (double) after);
    }

    @Test
    @DisplayName("is not changed by a failed run")
    void unchangedOnFailure() {
      when(transactionRepository.findBalanceMismatches())
          .thenReturn(List.of())
          .thenThrow(new IllegalStateException("database unavailable"));
      when(transactionRepository.findBalanceChainBreaks()).thenReturn(List.of());

      job.reconcile();
      double afterSuccess = lastSuccessfulRunTimestamp();
      assertThatThrownBy(() -> job.reconcile()).isInstanceOf(IllegalStateException.class);

      assertThat(afterSuccess).isPositive();
      assertThat(lastSuccessfulRunTimestamp()).isEqualTo(afterSuccess);
    }
  }

  @Nested
  @DisplayName("run()")
  class Run {

    @Test
    @DisplayName("delegates to reconcile and completes normally on success")
    void executesReconciliation() {
      when(transactionRepository.findBalanceMismatches()).thenReturn(List.of());
      when(transactionRepository.findBalanceChainBreaks()).thenReturn(List.of());

      assertThatCode(() -> job.run()).doesNotThrowAnyException();

      verify(transactionRepository).findBalanceMismatches();
      verify(transactionRepository).findBalanceChainBreaks();
      assertThat(runs("success")).isEqualTo(1.0);
      assertThat(logMessages(Level.ERROR)).isEmpty();
    }

    @Test
    @DisplayName("swallows runtime exceptions and logs the failure")
    void logsErrorAndDoesNotPropagate() {
      IllegalStateException failure = new IllegalStateException("database unavailable");
      when(transactionRepository.findBalanceMismatches()).thenThrow(failure);

      assertThatCode(() -> job.run()).doesNotThrowAnyException();

      assertThat(runs("failure")).isEqualTo(1.0);

      List<ILoggingEvent> errors = logAppender.list.stream()
          .filter(e -> e.getLevel() == Level.ERROR)
          .toList();

      assertThat(errors).hasSize(1);
      assertThat(errors.getFirst().getFormattedMessage())
          .isEqualTo(
              "Scheduled balance reconciliation failed. "
                  + "exceptionType=IllegalStateException"
          );
      assertThat(errors.getFirst().getThrowableProxy()).isNull();
      assertThat(errors.getFirst().getFormattedMessage())
          .doesNotContain("database unavailable");
    }
  }

  // ---------------------------------------------------------------------------
  // Helpers
  // ---------------------------------------------------------------------------

  private BalanceMismatch mismatch(long accountId) {
    BalanceMismatch mismatch = mock(BalanceMismatch.class);
    when(mismatch.getAccountId()).thenReturn(accountId);
    return mismatch;
  }

  private BalanceChainBreak chainBreak(long accountId, long transactionId) {
    BalanceChainBreak chainBreak = mock(BalanceChainBreak.class);
    when(chainBreak.getAccountId()).thenReturn(accountId);
    when(chainBreak.getTransactionId()).thenReturn(transactionId);
    return chainBreak;
  }

  private double runs(String outcome) {
    return meterRegistry.get(RUNS_METRIC)
        .tag("outcome", outcome)
        .counter()
        .count();
  }

  private double discrepancies(String type) {
    return meterRegistry.get(DISCREPANCIES_METRIC)
        .tag("type", type)
        .counter()
        .count();
  }

  private double lastRunAffectedAccounts() {
    return meterRegistry
        .get(LAST_SUCCESSFUL_RUN_AFFECTED_ACCOUNTS_METRIC)
        .gauge()
        .value();
  }

  private double lastSuccessfulRunTimestamp() {
    return meterRegistry.get(LAST_SUCCESSFUL_RUN_TIMESTAMP_METRIC).gauge().value();
  }

  private long durationCount() {
    return meterRegistry.get(DURATION_METRIC).timer().count();
  }

  private List<String> logMessages(Level level) {
    return logAppender.list.stream()
        .filter(e -> e.getLevel() == level)
        .map(ILoggingEvent::getFormattedMessage)
        .toList();
  }
}
