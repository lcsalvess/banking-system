package com.lcsalvess.dovaryn.service.audit.query.snapshot.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Publishes operational metrics for audit query snapshot cleanup.
 *
 * <p>Tracks execution outcomes, deleted snapshots, and execution duration.</p>
 */
public class SnapshotCleanupMetrics {

  private static final String RUNS_METRIC =
      "audit.snapshot.cleanup.runs";

  private static final String DELETED_SNAPSHOTS_METRIC =
      "audit.snapshot.cleanup.deleted";

  private static final String DURATION_METRIC =
      "audit.snapshot.cleanup.duration";

  /**
   * Represents the outcome of a cleanup execution.
   */
  public enum Outcome {
    SUCCESS,
    FAILURE
  }

  private final Map<Outcome, Counter> runCounters;
  private final Map<Outcome, Timer> durationTimers;
  private final Counter deletedSnapshotsCounter;

  /**
   * Creates the metrics publisher after registering its Micrometer meters.
   *
   * @param meterRegistry the registry used to publish operational metrics
   * @return the configured metrics publisher
   */
  public static SnapshotCleanupMetrics create(
      MeterRegistry meterRegistry
  ) {
    MeterRegistry registry = Objects.requireNonNull(
        meterRegistry,
        "The meter registry is required."
    );

    Map<Outcome, Counter> counters =
        new EnumMap<>(Outcome.class);

    Map<Outcome, Timer> timers =
        new EnumMap<>(Outcome.class);

    for (Outcome outcome : Outcome.values()) {
      String outcomeTag = tagValue(outcome);

      counters.put(
          outcome,
          Counter.builder(RUNS_METRIC)
              .description(
                  "Audit query snapshot cleanup executions by outcome"
              )
              .tag("outcome", outcomeTag)
              .register(registry)
      );

      timers.put(
          outcome,
          Timer.builder(DURATION_METRIC)
              .description(
                  "Audit query snapshot cleanup execution duration"
              )
              .tag("outcome", outcomeTag)
              .register(registry)
      );
    }

    Counter deletedCounter =
        Counter.builder(DELETED_SNAPSHOTS_METRIC)
            .description(
                "Audit query snapshots deleted by cleanup"
            )
            .register(registry);

    return new SnapshotCleanupMetrics(
        Map.copyOf(counters),
        Map.copyOf(timers),
        deletedCounter
    );
  }

  private SnapshotCleanupMetrics(
      Map<Outcome, Counter> runCounters,
      Map<Outcome, Timer> durationTimers,
      Counter deletedSnapshotsCounter
  ) {
    this.runCounters = runCounters;
    this.durationTimers = durationTimers;
    this.deletedSnapshotsCounter = deletedSnapshotsCounter;
  }

  /**
   * Records a cleanup execution.
   *
   * <p>Deleted snapshots are counted only for successful executions.</p>
   *
   * @param outcome          the execution outcome
   * @param deletedSnapshots the number of deleted snapshots
   * @param duration         the execution duration
   * @throws NullPointerException     if the outcome or duration is null
   * @throws IllegalArgumentException if the deleted count or duration is negative
   */
  public void recordRun(
      Outcome outcome,
      int deletedSnapshots,
      Duration duration
  ) {
    Outcome executionOutcome =
        Objects.requireNonNull(outcome, "outcome must not be null");

    Duration executionDuration =
        Objects.requireNonNull(duration, "duration must not be null");

    if (deletedSnapshots < 0) {
      throw new IllegalArgumentException(
          "deletedSnapshots must not be negative."
      );
    }

    if (executionDuration.isNegative()) {
      throw new IllegalArgumentException(
          "duration must not be negative."
      );
    }

    runCounters.get(executionOutcome).increment();

    durationTimers.get(executionOutcome)
        .record(executionDuration);

    if (executionOutcome == Outcome.SUCCESS && deletedSnapshots > 0) {
      deletedSnapshotsCounter.increment(deletedSnapshots);
    }
  }

  private static String tagValue(Outcome outcome) {
    return outcome.name().toLowerCase(Locale.ROOT);
  }
}
