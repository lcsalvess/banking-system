package com.lcsalvess.dovaryn.unit.service.transaction.idempotency;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.lcsalvess.dovaryn.repository.idempotency.IdempotencyRepository;
import com.lcsalvess.dovaryn.service.transaction.idempotency.IdempotencyCleanupJob;
import com.lcsalvess.dovaryn.service.transaction.idempotency.metrics.IdempotencyCleanupMetrics;
import com.lcsalvess.dovaryn.service.transaction.idempotency.metrics.IdempotencyCleanupMetrics.Outcome;
import com.lcsalvess.dovaryn.service.transaction.idempotency.metrics.IdempotencyCleanupMetrics.Trigger;
import java.time.Duration;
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
@DisplayName("Idempotency cleanup job tests")
class IdempotencyCleanupJobTests {

  private static final int RETENTION_DAYS = 7;

  @Mock
  private IdempotencyRepository idempotencyRepository;

  @Mock
  private IdempotencyCleanupMetrics cleanupMetrics;

  @Captor
  private ArgumentCaptor<Duration> durationCaptor;

  private IdempotencyCleanupJob cleanupJob;

  @BeforeEach
  void setUp() {
    cleanupJob = IdempotencyCleanupJob.create(
        idempotencyRepository,
        cleanupMetrics,
        RETENTION_DAYS
    );
  }

  @Nested
  @DisplayName("Job creation")
  class JobCreation {

    @Test
    @DisplayName("Should reject a retention period smaller than one day")
    void shouldRejectInvalidRetentionPeriod() {
      IllegalArgumentException exception = assertThrows(
          IllegalArgumentException.class,
          () -> IdempotencyCleanupJob.create(
              idempotencyRepository,
              cleanupMetrics,
              0
          )
      );

      assertEquals(
          "core.transaction.idempotency.retention-days must be greater than or equal to 1.",
          exception.getMessage()
      );

      verifyNoInteractions(idempotencyRepository, cleanupMetrics);
    }
  }

  @Nested
  @DisplayName("Successful cleanup")
  class SuccessfulCleanup {

    @Test
    @DisplayName("Should record a successful scheduled cleanup")
    void shouldRecordSuccessfulScheduledCleanup() {
      when(idempotencyRepository.deleteOlderThanDays(RETENTION_DAYS))
          .thenReturn(3);

      cleanupJob.cleanUp();

      verify(idempotencyRepository).deleteOlderThanDays(RETENTION_DAYS);

      verify(cleanupMetrics).recordRun(
          eq(Trigger.SCHEDULED),
          eq(Outcome.SUCCESS),
          eq(3),
          durationCaptor.capture()
      );

      assertFalse(durationCaptor.getValue().isNegative());
    }

    @Test
    @DisplayName("Should record a successful startup cleanup")
    void shouldRecordSuccessfulStartupCleanup() {
      when(idempotencyRepository.deleteOlderThanDays(RETENTION_DAYS))
          .thenReturn(2);

      cleanupJob.cleanUp(Trigger.STARTUP);

      verify(idempotencyRepository).deleteOlderThanDays(RETENTION_DAYS);

      verify(cleanupMetrics).recordRun(
          eq(Trigger.STARTUP),
          eq(Outcome.SUCCESS),
          eq(2),
          any(Duration.class)
      );
    }

    @Test
    @DisplayName("Should record successful cleanup when no records are deleted")
    void shouldRecordSuccessfulCleanupWithoutDeletedRecords() {
      when(idempotencyRepository.deleteOlderThanDays(RETENTION_DAYS))
          .thenReturn(0);

      cleanupJob.cleanUp();

      verify(cleanupMetrics).recordRun(
          eq(Trigger.SCHEDULED),
          eq(Outcome.SUCCESS),
          eq(0),
          any(Duration.class)
      );
    }
  }

  @Nested
  @DisplayName("Repository failure handling")
  class RepositoryFailureHandling {

    @Test
    @DisplayName(
        "Should record failure and propagate the original repository exception"
    )
    void shouldRecordFailureAndPropagateOriginalException() {
      IllegalStateException repositoryException =
          new IllegalStateException("Database operation failed.");

      when(idempotencyRepository.deleteOlderThanDays(RETENTION_DAYS))
          .thenThrow(repositoryException);

      IllegalStateException thrownException = assertThrows(
          IllegalStateException.class,
          () -> cleanupJob.cleanUp()
      );

      assertSame(repositoryException, thrownException);

      verify(cleanupMetrics).recordRun(
          eq(Trigger.SCHEDULED),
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
    @DisplayName(
        "Should not fail a successful cleanup when metrics publication fails"
    )
    void shouldNotFailSuccessfulCleanupWhenMetricsPublicationFails() {
      IllegalStateException metricsException =
          new IllegalStateException("Metrics publication failed.");

      when(idempotencyRepository.deleteOlderThanDays(RETENTION_DAYS))
          .thenReturn(3);

      doThrow(metricsException)
          .when(cleanupMetrics)
          .recordRun(
              eq(Trigger.SCHEDULED),
              eq(Outcome.SUCCESS),
              eq(3),
              any(Duration.class)
          );

      assertDoesNotThrow(() -> cleanupJob.cleanUp());

      verify(idempotencyRepository).deleteOlderThanDays(RETENTION_DAYS);
    }

    @Test
    @DisplayName(
        "Should preserve the repository exception when failure metrics publication fails"
    )
    void shouldPreserveRepositoryExceptionWhenFailureMetricsPublicationFails() {
      IllegalStateException repositoryException =
          new IllegalStateException("Database operation failed.");

      IllegalArgumentException metricsException =
          new IllegalArgumentException("Metrics publication failed.");

      when(idempotencyRepository.deleteOlderThanDays(RETENTION_DAYS))
          .thenThrow(repositoryException);

      doThrow(metricsException)
          .when(cleanupMetrics)
          .recordRun(
              eq(Trigger.SCHEDULED),
              eq(Outcome.FAILURE),
              eq(0),
              any(Duration.class)
          );

      IllegalStateException thrownException = assertThrows(
          IllegalStateException.class,
          () -> cleanupJob.cleanUp()
      );

      assertSame(repositoryException, thrownException);
    }
  }

  @Nested
  @DisplayName("Input validation")
  class InputValidation {

    @Test
    @DisplayName("Should reject a null trigger before accessing the repository")
    void shouldRejectNullTriggerBeforeRepositoryAccess() {
      NullPointerException exception = assertThrows(
          NullPointerException.class,
          () -> cleanupJob.cleanUp(null)
      );

      assertEquals("trigger must not be null", exception.getMessage());

      verifyNoInteractions(idempotencyRepository, cleanupMetrics);
    }
  }
}
