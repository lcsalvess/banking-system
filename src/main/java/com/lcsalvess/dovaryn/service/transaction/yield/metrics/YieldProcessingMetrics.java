package com.lcsalvess.dovaryn.service.transaction.yield.metrics;

import com.lcsalvess.dovaryn.service.transaction.yield.DailyYieldProcessingResult;
import com.lcsalvess.dovaryn.service.transaction.yield.DailyYieldRunStatus;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

/**
 * Publishes operational metrics for daily yield processing.
 *
 * <p>Tracks execution outcomes, processing results, retries, skipped accounts,
 * execution duration, and the timestamp of the most recent successful run.
 */
@Component
public class YieldProcessingMetrics {

  private static final String RUNS_METRIC =
      "yield.processing.runs";
  private static final String DURATION_METRIC =
      "yield.processing.duration";
  private static final String PERIODS_METRIC =
      "yield.processing.periods";
  private static final String ATTEMPTED_PERIODS_METRIC =
      "yield.processing.periods.attempted";
  private static final String RETRIES_METRIC =
      "yield.processing.retries";
  private static final String SKIPPED_ACCOUNTS_METRIC =
      "yield.processing.accounts.skipped";
  private static final String LAST_SUCCESSFUL_RUN_TIMESTAMP_METRIC =
      "yield.processing.last.successful.run.timestamp";

  /**
   * Values of the {@code result} tag that are not {@link DailyYieldProcessingResult}
   * constants. They must never equal a lower-cased enum name, otherwise
   * Micrometer would silently merge both counters into one.
   */
  public static final String FAILED_RESULT_TAG = "failed";
  public static final String UNKNOWN_RESULT_TAG = "unknown";

  private final Map<DailyYieldRunStatus, Counter> runCounters;
  private final Map<DailyYieldRunStatus, Timer> durationTimers;
  private final Map<DailyYieldProcessingResult, Counter> periodCounters;

  private final Counter attemptedPeriods;
  private final Counter failedPeriods;
  private final Counter unknownPeriods;
  private final Counter retries;
  private final Counter skippedAccounts;

  private final AtomicLong lastSuccessfulRunEpochSeconds =
      new AtomicLong();

  public YieldProcessingMetrics(MeterRegistry meterRegistry) {
    Map<DailyYieldRunStatus, Counter> counters =
        new EnumMap<>(DailyYieldRunStatus.class);

    Map<DailyYieldRunStatus, Timer> timers =
        new EnumMap<>(DailyYieldRunStatus.class);

    for (DailyYieldRunStatus status : DailyYieldRunStatus.values()) {
      String outcome = status.name().toLowerCase(Locale.ROOT);

      counters.put(
          status,
          Counter.builder(RUNS_METRIC)
              .description("Daily yield processing executions by outcome")
              .tag("outcome", outcome)
              .register(meterRegistry)
      );

      timers.put(
          status,
          Timer.builder(DURATION_METRIC)
              .description("Daily yield processing execution duration")
              .tag("outcome", outcome)
              .register(meterRegistry)
      );
    }

    this.runCounters = Map.copyOf(counters);
    this.durationTimers = Map.copyOf(timers);

    Map<DailyYieldProcessingResult, Counter> results =
        new EnumMap<>(DailyYieldProcessingResult.class);

    for (DailyYieldProcessingResult result
        : DailyYieldProcessingResult.values()) {
      results.put(
          result,
          registerPeriodCounter(
              meterRegistry,
              result.name().toLowerCase(Locale.ROOT)
          )
      );
    }

    this.periodCounters = Map.copyOf(results);

    this.attemptedPeriods = Counter.builder(ATTEMPTED_PERIODS_METRIC)
        .description("Daily yield processing periods attempted")
        .register(meterRegistry);

    this.failedPeriods = registerPeriodCounter(meterRegistry, FAILED_RESULT_TAG);
    this.unknownPeriods = registerPeriodCounter(meterRegistry, UNKNOWN_RESULT_TAG);

    this.retries = Counter.builder(RETRIES_METRIC)
        .description("Daily yield processing retry attempts")
        .register(meterRegistry);

    this.skippedAccounts = Counter.builder(SKIPPED_ACCOUNTS_METRIC)
        .description("Savings accounts skipped during daily yield processing")
        .register(meterRegistry);

    Gauge.builder(
            LAST_SUCCESSFUL_RUN_TIMESTAMP_METRIC,
            lastSuccessfulRunEpochSeconds,
            AtomicLong::doubleValue
        )
        .baseUnit("seconds")
        .description(
            "Unix time of the most recent successful daily yield run; "
                + "0 until the first one"
        )
        .register(meterRegistry);
  }

  /**
   * Records the outcome and duration of a daily yield execution.
   *
   * <p>The last successful run timestamp is updated only for fully completed runs.
   *
   * @param status      the final execution status
   * @param duration    the execution duration
   * @param completedAt the execution completion timestamp
   */
  public void recordRun(
      DailyYieldRunStatus status,
      Duration duration,
      Instant completedAt
  ) {
    DailyYieldRunStatus runStatus =
        Objects.requireNonNull(status, "status must not be null");

    Duration runDuration =
        Objects.requireNonNull(duration, "duration must not be null");

    Instant timestamp =
        Objects.requireNonNull(completedAt, "completedAt must not be null");

    runCounters.get(runStatus).increment();
    durationTimers.get(runStatus).record(runDuration);

    if (runStatus == DailyYieldRunStatus.COMPLETED) {
      lastSuccessfulRunEpochSeconds.set(timestamp.getEpochSecond());
    }
  }

  /**
   * Records a period that started processing.
   */
  public void recordAttemptedPeriod() {
    attemptedPeriods.increment();
  }

  /**
   * Records the result of a successfully processed period.
   *
   * @param result the processing result
   */
  public void recordPeriodResult(DailyYieldProcessingResult result) {
    periodCounters.get(
        Objects.requireNonNull(result, "result must not be null")
    ).increment();
  }

  /**
   * Records a period that failed during processing.
   */
  public void recordFailedPeriod() {
    failedPeriods.increment();
  }

  /**
   * Records a period with an unknown processing result.
   */
  public void recordUnknownPeriod() {
    unknownPeriods.increment();
  }

  /**
   * Records an additional attempt after a transient infrastructure failure.
   */
  public void recordRetry() {
    retries.increment();
  }

  /**
   * Records a savings account skipped during processing.
   */
  public void recordSkippedAccount() {
    skippedAccounts.increment();
  }

  private static Counter registerPeriodCounter(
      MeterRegistry meterRegistry,
      String result
  ) {
    return Counter.builder(PERIODS_METRIC)
        .description("Daily yield processing periods by result")
        .tag("result", result)
        .register(meterRegistry);
  }
}
