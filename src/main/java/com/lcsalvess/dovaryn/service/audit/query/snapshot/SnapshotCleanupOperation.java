package com.lcsalvess.dovaryn.service.audit.query.snapshot;

import com.lcsalvess.dovaryn.repository.audit.AuditEventQuerySnapshotRepository;
import java.time.Instant;
import java.util.Objects;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Executes the transactional cleanup of expired audit query snapshots.
 */
public class SnapshotCleanupOperation {

  private final AuditEventQuerySnapshotRepository snapshotRepository;

  /**
   * Creates the cleanup operation after validating its dependencies.
   *
   * @param snapshotRepository the repository used to delete expired snapshots
   * @return the configured cleanup operation
   */
  public static SnapshotCleanupOperation create(
      AuditEventQuerySnapshotRepository snapshotRepository
  ) {
    Objects.requireNonNull(
        snapshotRepository,
        "The audit query snapshot repository is required."
    );

    return new SnapshotCleanupOperation(snapshotRepository);
  }

  protected SnapshotCleanupOperation(
      AuditEventQuerySnapshotRepository snapshotRepository
  ) {
    this.snapshotRepository = snapshotRepository;
  }

  /**
   * Deletes expired audit query snapshots within an independent transaction.
   *
   * @param now the instant used to determine snapshot expiration
   * @return the number of deleted snapshots
   * @throws NullPointerException if the cleanup instant is {@code null}
   */
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public int execute(Instant now) {
    Objects.requireNonNull(now, "The cleanup instant is required.");

    return snapshotRepository.deleteExpired(now);
  }
}
