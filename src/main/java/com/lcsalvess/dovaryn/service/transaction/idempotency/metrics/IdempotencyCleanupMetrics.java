package com.lcsalvess.dovaryn.service.transaction.idempotency.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * Publishes operational metrics for transaction idempotency cleanup.
 *
 * <p>Tracks execution outcomes, deleted records, and execution duration,
 * distinguishing scheduled cleanups from startup recovery.
 */
@Component
public class IdempotencyCleanupMetrics {

  private static final String RUNS_METRIC =
      "idempotency.cleanup.runs";
  private static final String DELETED_RECORDS_METRIC =
      "idempotency.cleanup.deleted";
  private static final String DURATION_METRIC =
      "idempotency.cleanup.duration";

  /**
   * Identifies the mechanism that triggered a cleanup execution.
   */
  public enum Trigger {
    SCHEDULED,
    STARTUP
  }

  /**
   * Represents the outcome of a cleanup execution.
   */
  public enum Outcome {
    SUCCESS,
    FAILURE
  }

  private final Map<Trigger, Map<Outcome, Counter>> runCounters;
  private final Map<Trigger, Map<Outcome, Timer>> durationTimers;
  private final Map<Trigger, Counter> deletedRecordCounters;

  public IdempotencyCleanupMetrics(MeterRegistry meterRegistry) {
    Map<Trigger, Map<Outcome, Counter>> counters =
        new EnumMap<>(Trigger.class);

    Map<Trigger, Map<Outcome, Timer>> timers =
        new EnumMap<>(Trigger.class);

    Map<Trigger, Counter> deletedCounters =
        new EnumMap<>(Trigger.class);

    for (Trigger trigger : Trigger.values()) {
      String triggerTag = tagValue(trigger);

      Map<Outcome, Counter> triggerCounters =
          new EnumMap<>(Outcome.class);

      Map<Outcome, Timer> triggerTimers =
          new EnumMap<>(Outcome.class);

      for (Outcome outcome : Outcome.values()) {
        String outcomeTag = tagValue(outcome);

        triggerCounters.put(
            outcome,
            Counter.builder(RUNS_METRIC)
                .description(
                    "Transaction idempotency cleanup executions by outcome"
                )
                .tag("trigger", triggerTag)
                .tag("outcome", outcomeTag)
                .register(meterRegistry)
        );

        triggerTimers.put(
            outcome,
            Timer.builder(DURATION_METRIC)
                .description(
                    "Transaction idempotency cleanup execution duration"
                )
                .tag("trigger", triggerTag)
                .tag("outcome", outcomeTag)
                .register(meterRegistry)
        );
      }

      counters.put(trigger, Map.copyOf(triggerCounters));
      timers.put(trigger, Map.copyOf(triggerTimers));

      deletedCounters.put(
          trigger,
          Counter.builder(DELETED_RECORDS_METRIC)
              .description(
                  "Transaction idempotency records deleted by cleanup"
              )
              .tag("trigger", triggerTag)
              .register(meterRegistry)
      );
    }

    this.runCounters = Map.copyOf(counters);
    this.durationTimers = Map.copyOf(timers);
    this.deletedRecordCounters = Map.copyOf(deletedCounters);
  }

  /**
   * Records a cleanup execution.
   *
   * <p>Deleted records are counted only when the supplied amount is positive.
   *
   * @param trigger        the mechanism that initiated the cleanup
   * @param outcome        the execution outcome
   * @param deletedRecords the number of deleted records
   * @param duration       the execution duration
   */
  public void recordRun(
      Trigger trigger,
      Outcome outcome,
      int deletedRecords,
      Duration duration
  ) {
    Trigger executionTrigger =
        Objects.requireNonNull(trigger, "trigger must not be null");

    Outcome executionOutcome =
        Objects.requireNonNull(outcome, "outcome must not be null");

    Duration executionDuration =
        Objects.requireNonNull(duration, "duration must not be null");

    if (deletedRecords < 0) {
      throw new IllegalArgumentException(
          "deletedRecords must not be negative."
      );
    }

    if (executionDuration.isNegative()) {
      throw new IllegalArgumentException(
          "duration must not be negative."
      );
    }

    runCounters.get(executionTrigger)
        .get(executionOutcome)
        .increment();

    durationTimers.get(executionTrigger)
        .get(executionOutcome)
        .record(executionDuration);

    if (deletedRecords > 0) {
      deletedRecordCounters.get(executionTrigger)
          .increment(deletedRecords);
    }
  }

  private static String tagValue(Enum<?> value) {
    return value.name().toLowerCase(Locale.ROOT);
  }
}
