package com.lcsalvess.dovaryn.service.transaction.yield.processing;

import com.lcsalvess.dovaryn.context.correlation.CorrelationIdContext;
import com.lcsalvess.dovaryn.entity.account.AccountStatus;
import com.lcsalvess.dovaryn.entity.account.SavingsAccount;
import com.lcsalvess.dovaryn.repository.AccountRepository;
import com.lcsalvess.dovaryn.service.transaction.yield.metrics.DailyYieldRunMetrics;
import com.lcsalvess.dovaryn.util.time.AppTimeZone;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Schedules and coordinates daily yield processing for active savings accounts.
 *
 * <p>Retrieves accounts in bounded batches, delegates account-level processing
 * and delegates execution finalization to a dedicated component.
 */
@Component
public class DailyYieldScheduler {

  private static final Logger log =
      LoggerFactory.getLogger(DailyYieldScheduler.class);

  private static final int BATCH_SIZE = 100;

  private final AccountRepository accountRepository;
  private final DailyYieldAccountProcessor accountProcessor;
  private final DailyYieldRunFinalizer runFinalizer;
  private final Clock clock;

  public DailyYieldScheduler(
      AccountRepository accountRepository,
      DailyYieldAccountProcessor accountProcessor,
      DailyYieldRunFinalizer runFinalizer,
      Clock clock
  ) {
    this.accountRepository = accountRepository;
    this.accountProcessor = accountProcessor;
    this.runFinalizer = runFinalizer;
    this.clock = clock;
  }

  /**
   * Processes pending yield dates for active savings accounts.
   *
   * <p>Accounts are retrieved in batches using their database identifiers
   * as pagination cursors. A dedicated correlation context is maintained
   * throughout the execution, including finalization.
   *
   * <p>Execution finalization is delegated to {@link DailyYieldRunFinalizer}.
   * Fatal errors are propagated after finalization.
   */
  @Scheduled(
      cron = "${core.yield.daily.cron}",
      zone = AppTimeZone.ID
  )
  public void processDailyYields() {
    long startNanos = System.nanoTime();
    LocalDate referenceDate = LocalDate.now(clock);

    try (CorrelationIdContext.Scope ignored =
             CorrelationIdContext.open(UUID.randomUUID())) {

      long lastId = 0L;

      DailyYieldRunMetrics metrics = new DailyYieldRunMetrics();
      boolean finished = false;
      Error processingError = null;

      try {
        log.info(
            "Starting daily yield processing for {}",
            referenceDate
        );

        while (true) {
          List<SavingsAccount> batch =
              accountRepository.findNextSavingsAccountsByStatus(
                  AccountStatus.ACTIVE,
                  lastId,
                  PageRequest.of(0, BATCH_SIZE)
              );

          if (batch.isEmpty()) {
            break;
          }

          for (SavingsAccount account : batch) {
            lastId = account.getId();

            accountProcessor.processAccount(
                account,
                referenceDate,
                metrics
            );
          }
        }

        // Only a normally completed processing loop can be considered finished.
        finished = true;

      } catch (InterruptedException ex) {
        Thread.currentThread().interrupt();

        log.warn(
            "Daily yield processing was interrupted after "
                + "accountId={}. exceptionType={}",
            lastId,
            ex.getClass().getSimpleName()
        );

      } catch (RuntimeException ex) {
        log.error(
            "Daily yield processing stopped while retrieving "
                + "accounts after accountId={}. exceptionType={}",
            lastId,
            ex.getClass().getSimpleName()
        );

      } catch (Error ex) {
        processingError = ex;

      } finally {
        runFinalizer.finalizeRun(
            referenceDate,
            finished,
            metrics,
            startNanos,
            processingError
        );
      }

      if (processingError != null) {
        throw processingError;
      }
    }
  }
}
