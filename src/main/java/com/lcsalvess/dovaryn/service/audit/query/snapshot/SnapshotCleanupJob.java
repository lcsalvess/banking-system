package com.lcsalvess.dovaryn.service.audit.query.snapshot;

import java.util.Objects;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Schedules the cleanup of expired audit event query snapshots.
 */
public class SnapshotCleanupJob {

  private final SnapshotCleanupService cleanupService;

  /**
   * Creates the cleanup job after validating its dependencies.
   *
   * @param cleanupService the service responsible for coordinating cleanup
   * @return the configured cleanup job
   */
  public static SnapshotCleanupJob create(
      SnapshotCleanupService cleanupService
  ) {
    Objects.requireNonNull(
        cleanupService,
        "The snapshot cleanup service is required."
    );

    return new SnapshotCleanupJob(cleanupService);
  }

  private SnapshotCleanupJob(
      SnapshotCleanupService cleanupService
  ) {
    this.cleanupService = cleanupService;
  }

  /**
   * Triggers the scheduled cleanup execution.
   */
  @Scheduled(
      cron = "${core.audit.snapshot.cleanup-cron:0 */5 * * * *}",
      zone = "America/Sao_Paulo"
  )
  public void cleanUp() {
    cleanupService.cleanUp();
  }
}
