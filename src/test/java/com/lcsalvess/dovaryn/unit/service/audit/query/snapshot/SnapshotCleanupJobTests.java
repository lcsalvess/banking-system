package com.lcsalvess.dovaryn.unit.service.audit.query.snapshot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;

import com.lcsalvess.dovaryn.service.audit.query.snapshot.SnapshotCleanupJob;
import com.lcsalvess.dovaryn.service.audit.query.snapshot.SnapshotCleanupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.annotation.Scheduled;

@ExtendWith(MockitoExtension.class)
@DisplayName("Snapshot cleanup job tests")
class SnapshotCleanupJobTests {

  @Mock
  private SnapshotCleanupService cleanupService;

  private SnapshotCleanupJob cleanupJob;

  @BeforeEach
  void setUp() {
    cleanupJob = SnapshotCleanupJob.create(cleanupService);
  }

  @Test
  @DisplayName("Should delegate cleanup execution to the service")
  void shouldDelegateCleanupExecution() {
    cleanupJob.cleanUp();

    verify(cleanupService).cleanUp();
  }

  @Test
  @DisplayName("Should reject a null cleanup service")
  void shouldRejectNullCleanupService() {
    assertThrows(
        NullPointerException.class,
        () -> SnapshotCleanupJob.create(null)
    );
  }

  @Test
  @DisplayName("Should declare the configured scheduled cleanup")
  void shouldDeclareScheduledCleanup() throws NoSuchMethodException {
    Scheduled scheduled = SnapshotCleanupJob.class
        .getMethod("cleanUp")
        .getAnnotation(Scheduled.class);

    assertEquals(
        "${core.audit.snapshot.cleanup-cron:0 */5 * * * *}",
        scheduled.cron()
    );

    assertEquals(
        "America/Sao_Paulo",
        scheduled.zone()
    );
  }
}
