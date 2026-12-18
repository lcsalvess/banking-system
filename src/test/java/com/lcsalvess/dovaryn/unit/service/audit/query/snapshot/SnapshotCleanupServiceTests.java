package com.lcsalvess.dovaryn.unit.service.audit.query.snapshot;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lcsalvess.dovaryn.service.audit.query.snapshot.SnapshotCleanupOperation;
import com.lcsalvess.dovaryn.service.audit.query.snapshot.SnapshotCleanupService;
import com.lcsalvess.dovaryn.service.audit.query.snapshot.metrics.SnapshotCleanupMetrics;
import com.lcsalvess.dovaryn.service.audit.query.snapshot.metrics.SnapshotCleanupMetrics.Outcome;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("Snapshot cleanup service tests")
class SnapshotCleanupServiceTests {

  private static final Instant NOW =
      Instant.parse("2026-12-18T12:00:00Z");

  private static final Clock CLOCK =
      Clock.fixed(NOW, ZoneOffset.UTC);

  @Mock
  private SnapshotCleanupOperation cleanupOperation;

  @Mock
  private SnapshotCleanupMetrics cleanupMetrics;

  @Captor
  private ArgumentCaptor<Duration> durationCaptor;

  private SnapshotCleanupService cleanupService;

  @BeforeEach
  void setUp() {
    cleanupService = SnapshotCleanupService.create(
        cleanupOperation,
        cleanupMetrics,
        CLOCK
    );
  }

  @Test
  @DisplayName("Should reject a null cleanup operation")
  void shouldRejectNullCleanupOperation() {
    assertThrows(
        NullPointerException.class,
        () -> SnapshotCleanupService.create(
            null,
            cleanupMetrics,
            CLOCK
        )
    );
  }

  @Test
  @DisplayName("Should reject null cleanup metrics")
  void shouldRejectNullCleanupMetrics() {
    assertThrows(
        NullPointerException.class,
        () -> SnapshotCleanupService.create(
            cleanupOperation,
            null,
            CLOCK
        )
    );
  }

  @Test
  @DisplayName("Should reject a null clock")
  void shouldRejectNullClock() {
    assertThrows(
        NullPointerException.class,
        () -> SnapshotCleanupService.create(
            cleanupOperation,
            cleanupMetrics,
            null
        )
    );
  }

  @Nested
  @DisplayName("Successful cleanup")
  class SuccessfulCleanup {

    @Test
    @DisplayName("Should record successful cleanup and deleted snapshots")
    void shouldRecordSuccessfulCleanup() {
      when(cleanupOperation.execute(NOW))
          .thenReturn(3);

      cleanupService.cleanUp();

      verify(cleanupOperation).execute(NOW);

      verify(cleanupMetrics).recordRun(
          eq(Outcome.SUCCESS),
          eq(3),
          durationCaptor.capture()
      );

      assertFalse(durationCaptor.getValue().isNegative());
    }

    @Test
    @DisplayName("Should record successful cleanup without deleted snapshots")
    void shouldRecordSuccessfulCleanupWithoutDeletedSnapshots() {
      when(cleanupOperation.execute(NOW))
          .thenReturn(0);

      cleanupService.cleanUp();

      verify(cleanupMetrics).recordRun(
          eq(Outcome.SUCCESS),
          eq(0),
          any(Duration.class)
      );
    }
  }

  @Nested
  @DisplayName("Cleanup failure handling")
  class CleanupFailureHandling {

    @Test
    @DisplayName("Should record failure and propagate the original exception")
    void shouldRecordFailureAndPropagateOriginalException() {
      IllegalStateException operationException =
          new IllegalStateException("Database unavailable.");

      when(cleanupOperation.execute(NOW))
          .thenThrow(operationException);

      IllegalStateException thrownException = assertThrows(
          IllegalStateException.class,
          () -> cleanupService.cleanUp()
      );

      assertSame(operationException, thrownException);

      verify(cleanupMetrics).recordRun(
          eq(Outcome.FAILURE),
          eq(0),
          any(Duration.class)
      );
    }
  }

  @Nested
  @DisplayName("Metrics failure isolation")
  class MetricsFailureIsolation {

    @Test
    @DisplayName("Should preserve successful cleanup when metrics publication fails")
    void shouldPreserveSuccessfulCleanupWhenMetricsPublicationFails() {
      when(cleanupOperation.execute(NOW))
          .thenReturn(3);

      doThrow(new IllegalStateException("Metrics unavailable."))
          .when(cleanupMetrics)
          .recordRun(
              eq(Outcome.SUCCESS),
              eq(3),
              any(Duration.class)
          );

      assertDoesNotThrow(() -> cleanupService.cleanUp());

      verify(cleanupOperation).execute(NOW);
    }

    @Test
    @DisplayName("Should preserve operation exception when failure metrics publication fails")
    void shouldPreserveOperationExceptionWhenFailureMetricsPublicationFails() {
      IllegalStateException operationException =
          new IllegalStateException("Database unavailable.");

      when(cleanupOperation.execute(NOW))
          .thenThrow(operationException);

      doThrow(new IllegalArgumentException("Metrics unavailable."))
          .when(cleanupMetrics)
          .recordRun(
              eq(Outcome.FAILURE),
              eq(0),
              any(Duration.class)
          );

      IllegalStateException thrownException = assertThrows(
          IllegalStateException.class,
          () -> cleanupService.cleanUp()
      );

      assertSame(operationException, thrownException);
    }
  }
}
