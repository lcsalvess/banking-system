package com.lcsalvess.dovaryn.service.transaction.idempotency;

import com.lcsalvess.dovaryn.config.executor.TaskExecutorConfig;
import com.lcsalvess.dovaryn.service.transaction.idempotency.metrics.IdempotencyCleanupMetrics.Trigger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;

/**
 * Removes expired idempotency records after application startup.
 *
 * <p>The cleanup runs asynchronously so that application readiness does not
 * depend on the completion of the cleanup task.
 */
@Component
@Profile("!test")
public class IdempotencyCleanupStartupRecovery {

  private static final Logger log =
      LoggerFactory.getLogger(IdempotencyCleanupStartupRecovery.class);

  private final IdempotencyCleanupJob cleanupJob;
  private final TaskExecutor taskExecutor;

  public IdempotencyCleanupStartupRecovery(
      IdempotencyCleanupJob cleanupJob,
      @Qualifier(TaskExecutorConfig.STARTUP_RECOVERY_EXECUTOR)
      TaskExecutor taskExecutor
  ) {
    this.cleanupJob = cleanupJob;
    this.taskExecutor = taskExecutor;
  }

  /**
   * Schedules the cleanup of expired idempotency records after application startup.
   *
   * <p>Executes the cleanup asynchronously using a dedicated task executor
   * and logs sanitized exception metadata without interrupting the application.
   */
  @EventListener(ApplicationReadyEvent.class)
  public void cleanUpExpiredRequestsOnStartup() {
    taskExecutor.execute(() -> {
      try {
        log.info(
            "Triggering idempotency cleanup after application startup."
        );

        cleanupJob.cleanUp(Trigger.STARTUP);

      } catch (RuntimeException ex) {
        log.error(
            "Idempotency cleanup after startup failed unexpectedly. "
                + "exceptionType={}",
            ex.getClass().getSimpleName()
        );
      }
    });
  }
}
