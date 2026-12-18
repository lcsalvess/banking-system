package com.lcsalvess.dovaryn.unit.service.audit.query.snapshot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.lcsalvess.dovaryn.repository.audit.AuditEventQuerySnapshotRepository;
import com.lcsalvess.dovaryn.service.audit.query.snapshot.SnapshotCleanupOperation;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@ExtendWith(MockitoExtension.class)
@DisplayName("Snapshot cleanup operation tests")
class SnapshotCleanupOperationTests {

  private static final Instant NOW =
      Instant.parse("2026-12-18T12:00:00Z");

  @Mock
  private AuditEventQuerySnapshotRepository snapshotRepository;

  private SnapshotCleanupOperation cleanupOperation;

  @BeforeEach
  void setUp() {
    cleanupOperation = SnapshotCleanupOperation.create(snapshotRepository);
  }

  @Test
  @DisplayName("Should return the number of deleted snapshots")
  void shouldReturnDeletedSnapshotCount() {
    when(snapshotRepository.deleteExpired(NOW))
        .thenReturn(3);

    int deletedSnapshots = cleanupOperation.execute(NOW);

    assertEquals(3, deletedSnapshots);
    verify(snapshotRepository).deleteExpired(NOW);
  }

  @Test
  @DisplayName("Should return zero when no snapshots have expired")
  void shouldReturnZeroWhenNoSnapshotsHaveExpired() {
    when(snapshotRepository.deleteExpired(NOW))
        .thenReturn(0);

    int deletedSnapshots = cleanupOperation.execute(NOW);

    assertEquals(0, deletedSnapshots);
    verify(snapshotRepository).deleteExpired(NOW);
  }

  @Test
  @DisplayName("Should propagate repository failures")
  void shouldPropagateRepositoryFailures() {
    IllegalStateException repositoryException =
        new IllegalStateException("Database unavailable.");

    when(snapshotRepository.deleteExpired(NOW))
        .thenThrow(repositoryException);

    IllegalStateException thrownException = assertThrows(
        IllegalStateException.class,
        () -> cleanupOperation.execute(NOW)
    );

    assertSame(repositoryException, thrownException);
    verify(snapshotRepository).deleteExpired(NOW);
  }

  @Test
  @DisplayName("Should reject a null cleanup instant")
  void shouldRejectNullCleanupInstant() {
    assertThrows(
        NullPointerException.class,
        () -> cleanupOperation.execute(null)
    );

    verifyNoInteractions(snapshotRepository);
  }

  @Test
  @DisplayName("Should reject a null repository")
  void shouldRejectNullRepository() {
    assertThrows(
        NullPointerException.class,
        () -> SnapshotCleanupOperation.create(null)
    );
  }

  @Test
  @DisplayName("Should declare a transactional cleanup operation")
  void shouldDeclareTransactionalOperation() throws NoSuchMethodException {
    Transactional transactional = SnapshotCleanupOperation.class
        .getMethod("execute", Instant.class)
        .getAnnotation(Transactional.class);

    assertNotNull(transactional);
    assertEquals(
        Propagation.REQUIRES_NEW,
        transactional.propagation()
    );
  }
}
