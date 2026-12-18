package com.lcsalvess.dovaryn.unit.service.audit.query.snapshot.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.lcsalvess.dovaryn.service.audit.query.snapshot.metrics.SnapshotCleanupMetrics;
import com.lcsalvess.dovaryn.service.audit.query.snapshot.metrics.SnapshotCleanupMetrics.Outcome;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Snapshot cleanup metrics tests")
class SnapshotCleanupMetricsTests {

  private static final String RUNS_METRIC =
      "audit.snapshot.cleanup.runs";

  private static final String DELETED_METRIC =
      "audit.snapshot.cleanup.deleted";

  private static final String DURATION_METRIC =
      "audit.snapshot.cleanup.duration";

  private SimpleMeterRegistry meterRegistry;
  private SnapshotCleanupMetrics cleanupMetrics;

  @BeforeEach
  void setUp() {
    meterRegistry = new SimpleMeterRegistry();
    cleanupMetrics = SnapshotCleanupMetrics.create(meterRegistry);
  }

  @Test
  @DisplayName("Should reject a null meter registry")
  void shouldRejectNullMeterRegistry() {
    assertThrows(
        NullPointerException.class,
        () -> SnapshotCleanupMetrics.create(null)
    );
  }

  @Test
  @DisplayName("Should record successful cleanup and deleted snapshots")
  void shouldRecordSuccessfulCleanup() {
    cleanupMetrics.recordRun(
        Outcome.SUCCESS,
        3,
        Duration.ofMillis(150)
    );

    assertEquals(
        1.0,
        meterRegistry.get(RUNS_METRIC)
            .tag("outcome", "success")
            .counter()
            .count()
    );

    assertEquals(
        3.0,
        meterRegistry.get(DELETED_METRIC)
            .counter()
            .count()
    );

    assertEquals(
        1,
        meterRegistry.get(DURATION_METRIC)
            .tag("outcome", "success")
            .timer()
            .count()
    );
  }

  @Test
  @DisplayName("Should record successful cleanup without deleted snapshots")
  void shouldRecordSuccessfulCleanupWithoutDeletedSnapshots() {
    cleanupMetrics.recordRun(
        Outcome.SUCCESS,
        0,
        Duration.ofMillis(50)
    );

    assertEquals(
        1.0,
        meterRegistry.get(RUNS_METRIC)
            .tag("outcome", "success")
            .counter()
            .count()
    );

    assertEquals(
        0.0,
        meterRegistry.get(DELETED_METRIC)
            .counter()
            .count()
    );
  }

  @Test
  @DisplayName("Should record failed cleanup without counting deleted snapshots")
  void shouldRecordFailedCleanup() {
    cleanupMetrics.recordRun(
        Outcome.FAILURE,
        3,
        Duration.ofMillis(200)
    );

    assertEquals(
        1.0,
        meterRegistry.get(RUNS_METRIC)
            .tag("outcome", "failure")
            .counter()
            .count()
    );

    assertEquals(
        0.0,
        meterRegistry.get(DELETED_METRIC)
            .counter()
            .count()
    );

    assertEquals(
        1,
        meterRegistry.get(DURATION_METRIC)
            .tag("outcome", "failure")
            .timer()
            .count()
    );
  }

  @Test
  @DisplayName("Should reject a null outcome")
  void shouldRejectNullOutcome() {
    assertThrows(
        NullPointerException.class,
        () -> cleanupMetrics.recordRun(
            null,
            0,
            Duration.ZERO
        )
    );
  }

  @Test
  @DisplayName("Should reject a null duration")
  void shouldRejectNullDuration() {
    assertThrows(
        NullPointerException.class,
        () -> cleanupMetrics.recordRun(
            Outcome.SUCCESS,
            0,
            null
        )
    );
  }

  @Test
  @DisplayName("Should reject a negative deleted snapshot count")
  void shouldRejectNegativeDeletedSnapshotCount() {
    assertThrows(
        IllegalArgumentException.class,
        () -> cleanupMetrics.recordRun(
            Outcome.SUCCESS,
            -1,
            Duration.ZERO
        )
    );
  }

  @Test
  @DisplayName("Should reject a negative duration")
  void shouldRejectNegativeDuration() {
    assertThrows(
        IllegalArgumentException.class,
        () -> cleanupMetrics.recordRun(
            Outcome.SUCCESS,
            0,
            Duration.ofNanos(-1)
        )
    );
  }
}
