package com.lcsalvess.dovaryn.unit.service.transaction.yield;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.lcsalvess.dovaryn.context.correlation.CorrelationIdContext;
import com.lcsalvess.dovaryn.entity.account.AccountStatus;
import com.lcsalvess.dovaryn.entity.account.SavingsAccount;
import com.lcsalvess.dovaryn.entity.audit.AuditOutcome;
import com.lcsalvess.dovaryn.exception.account.AccountIsNotActiveException;
import com.lcsalvess.dovaryn.repository.AccountRepository;
import com.lcsalvess.dovaryn.service.audit.recording.AuditTrailRecorder;
import com.lcsalvess.dovaryn.service.transaction.yield.DailyYieldProcessingResult;
import com.lcsalvess.dovaryn.service.transaction.yield.DailyYieldRunStatus;
import com.lcsalvess.dovaryn.service.transaction.yield.DailyYieldScheduler;
import com.lcsalvess.dovaryn.service.transaction.yield.DailyYieldService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class DailyYieldSchedulerTests {

  private static final ZoneId ZONE =
      ZoneId.of("America/Sao_Paulo");

  private static final LocalDateTime NOW =
      LocalDateTime.of(2026, 1, 15, 0, 5);

  private static final LocalDate TODAY =
      NOW.toLocalDate();

  private static final Clock CLOCK =
      Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);

  private static final String SENSITIVE_ACCOUNT_NUMBER =
      "99999999999999999999";

  private static final String SENSITIVE_ACCOUNT_DIGIT = "8";

  private static final String SENSITIVE_EXCEPTION_MESSAGE =
      "Sensitive SQL value: 888888";

  @Mock
  private AccountRepository accountRepository;

  @Mock
  private AuditTrailRecorder auditTrailRecorder;

  @Mock
  private DailyYieldService dailyYieldService;

  private DailyYieldScheduler scheduler;

  private Logger schedulerLogger;
  private ListAppender<ILoggingEvent> logAppender;

  @BeforeEach
  void setUp() {
    scheduler = new DailyYieldScheduler(
        accountRepository,
        dailyYieldService,
        auditTrailRecorder,
        CLOCK
    );

    schedulerLogger =
        (Logger) LoggerFactory.getLogger(DailyYieldScheduler.class);

    logAppender = new ListAppender<>();
    logAppender.start();

    schedulerLogger.addAppender(logAppender);
  }

  @AfterEach
  void tearDown() {
    schedulerLogger.detachAppender(logAppender);
    logAppender.stop();

    CorrelationIdContext.clear();
  }

  @Nested
  @DisplayName("Account batch processing")
  class AccountBatchProcessing {

    @Test
    @DisplayName("Should process all active savings accounts in batches")
    void shouldProcessAllSavingsAccountsInBatches() {
      SavingsAccount first = savingsAccount(
          1L, "00001", "1"
      );

      SavingsAccount second = savingsAccount(
          2L, "00002", "2"
      );

      givenAccounts(first, second);
      givenYieldResult(first, TODAY, DailyYieldProcessingResult.APPLIED);
      givenYieldResult(second, TODAY, DailyYieldProcessingResult.APPLIED);

      scheduler.processDailyYields();

      verifyBatchLookups(2L);
      verifyTodayYieldCall(first);
      verifyTodayYieldCall(second);

      verifyNoMoreInteractions(accountRepository, dailyYieldService);
    }

    @Test
    @DisplayName("Should finish when there are no active savings accounts")
    void shouldFinishWhenThereAreNoActiveSavingsAccounts() {
      givenAccounts();

      scheduler.processDailyYields();

      verifyBatchLookups();

      verifyNoMoreInteractions(accountRepository);
      verifyNoInteractions(dailyYieldService, auditTrailRecorder);
    }

    @Test
    @DisplayName("Should continue processing when one account fails")
    void shouldContinueProcessingWhenOneAccountFails() {
      SavingsAccount first = savingsAccount(
          1L, "00001", "1"
      );

      SavingsAccount second = savingsAccount(
          2L, "00002", "2"
      );

      givenAccounts(first, second);

      when(dailyYieldService.processDailyYieldForDate(
          first.getAccountNumber(),
          first.getDigit(),
          TODAY
      )).thenThrow(
          new IllegalStateException("Simulated failure")
      );

      givenYieldResult(
          second,
          TODAY,
          DailyYieldProcessingResult.APPLIED
      );

      scheduler.processDailyYields();

      verifyBatchLookups(2L);
      verifyTodayYieldCall(first);
      verifyTodayYieldCall(second);

      verifyNoMoreInteractions(accountRepository, dailyYieldService);
    }

    @Test
    @DisplayName("Should continue after an account has no yield available")
    void shouldContinueWhenYieldIsNotAvailable() {
      SavingsAccount first = savingsAccount(
          1L, "00001", "1"
      );

      SavingsAccount second = savingsAccount(
          2L, "00002", "2"
      );

      givenAccounts(first, second);

      givenYieldResult(
          first,
          TODAY,
          DailyYieldProcessingResult.NO_YIELD_AVAILABLE
      );

      givenYieldResult(
          second,
          TODAY,
          DailyYieldProcessingResult.APPLIED
      );

      scheduler.processDailyYields();

      verifyBatchLookups(2L);
      verifyTodayYieldCall(first);
      verifyTodayYieldCall(second);

      verifyNoMoreInteractions(accountRepository, dailyYieldService);
    }
  }

  @Nested
  @DisplayName("Infrastructure failure handling")
  class InfrastructureFailureHandling {

    @Test
    @DisplayName("Should log aborted when fetching the next batch fails")
    void shouldLogAbortedWhenFetchingNextBatchFails() {
      SavingsAccount first = savingsAccount(
          1L, "00001", "1"
      );

      SavingsAccount second = savingsAccount(
          2L, "00002", "2"
      );

      givenBatchLookupFailure(first, second);

      givenYieldResult(first, TODAY, DailyYieldProcessingResult.APPLIED);
      givenYieldResult(second, TODAY, DailyYieldProcessingResult.APPLIED);

      scheduler.processDailyYields();

      assertTrue(
          DailyYieldSchedulerTests.this.eventsAt(Level.INFO).stream()
              .map(ILoggingEvent::getFormattedMessage)
              .anyMatch(message ->
                  message.contains(
                      "Daily yield processing aborted for " + TODAY
                  )
              ),
          "The scheduler should log that processing was aborted."
      );

      List<ILoggingEvent> errors =
          DailyYieldSchedulerTests.this.eventsAt(Level.ERROR);

      assertEquals(
          1,
          errors.size(),
          "The batch retrieval failure should generate one error."
      );

      ILoggingEvent error = errors.getFirst();

      assertTrue(
          error.getFormattedMessage().contains(
              "Daily yield processing stopped while retrieving accounts"
          )
      );

      assertTrue(
          error.getFormattedMessage().contains("accountId=2")
      );

      assertTrue(
          error.getFormattedMessage().contains(
              "exceptionType=IllegalStateException"
          )
      );

      DailyYieldSchedulerTests.this.assertSanitizedLog(
          error,
          first.getAccountNumber(),
          second.getAccountNumber(),
          "Simulated batch lookup failure"
      );

      verifyBatchLookups(2L);
      verifyTodayYieldCall(first);
      verifyTodayYieldCall(second);

      verifyNoMoreInteractions(accountRepository, dailyYieldService);
    }

    @Test
    @DisplayName("Should retry transient infrastructure failures")
    void shouldRetryTransientInfrastructureFailures() {
      SavingsAccount account = savingsAccount(
          1L, "00001", "1"
      );

      givenAccounts(account);

      when(dailyYieldService.processDailyYieldForDate(
          account.getAccountNumber(),
          account.getDigit(),
          TODAY
      ))
          .thenThrow(
              new PessimisticLockingFailureException(
                  "Simulated temporary lock failure"
              )
          )
          .thenReturn(DailyYieldProcessingResult.APPLIED);

      scheduler.processDailyYields();

      verifyBatchLookups(1L);

      verify(dailyYieldService, times(2)).processDailyYieldForDate(
          account.getAccountNumber(),
          account.getDigit(),
          TODAY
      );

      verifyNoMoreInteractions(accountRepository, dailyYieldService);
    }

    @Test
    @DisplayName("Should continue with other accounts after exhausting retries")
    void shouldContinueWhenRetriesAreExhausted() {
      SavingsAccount first = savingsAccount(
          1L,
          SENSITIVE_ACCOUNT_NUMBER,
          SENSITIVE_ACCOUNT_DIGIT
      );

      SavingsAccount second = savingsAccount(
          2L, "00002", "2"
      );

      givenAccounts(first, second);

      when(dailyYieldService.processDailyYieldForDate(
          first.getAccountNumber(),
          first.getDigit(),
          TODAY
      )).thenThrow(
          new PessimisticLockingFailureException("Temporary failure")
      );

      givenYieldResult(second, TODAY, DailyYieldProcessingResult.APPLIED);

      scheduler.processDailyYields();

      List<ILoggingEvent> warnings =
          DailyYieldSchedulerTests.this.eventsAt(Level.WARN);

      List<ILoggingEvent> errors =
          DailyYieldSchedulerTests.this.eventsAt(Level.ERROR);

      assertEquals(
          2,
          warnings.size(),
          "The first two attempts should generate warnings."
      );

      assertEquals(
          1,
          errors.size(),
          "The final failed attempt should generate one error."
      );

      for (int attempt = 1; attempt <= 2; attempt++) {
        ILoggingEvent warning = warnings.get(attempt - 1);

        assertTrue(
            warning.getFormattedMessage().contains("accountId=1")
        );

        assertTrue(
            warning.getFormattedMessage().contains(
                "Attempt " + attempt + "/3"
            )
        );

        assertTrue(
            warning.getFormattedMessage().contains(
                "exceptionType=PessimisticLockingFailureException"
            )
        );

        DailyYieldSchedulerTests.this.assertSanitizedLog(
            warning,
            first.getAccountNumber(),
            first.getDigit(),
            "Temporary failure"
        );
      }

      ILoggingEvent finalFailure = errors.getFirst();

      assertTrue(
          finalFailure.getFormattedMessage().contains("accountId=1")
      );

      assertTrue(
          finalFailure.getFormattedMessage().contains(TODAY.toString())
      );

      assertTrue(
          finalFailure.getFormattedMessage().contains(
              "exceptionType=PessimisticLockingFailureException"
          )
      );

      DailyYieldSchedulerTests.this.assertSanitizedLog(
          finalFailure,
          first.getAccountNumber(),
          first.getDigit(),
          "Temporary failure"
      );

      verifyBatchLookups(2L);

      verify(dailyYieldService, times(3)).processDailyYieldForDate(
          first.getAccountNumber(),
          first.getDigit(),
          TODAY
      );

      verifyTodayYieldCall(second);

      verifyNoMoreInteractions(accountRepository, dailyYieldService);
    }
  }

  @Nested
  @DisplayName("Log sanitization")
  class LogSanitization {

    @Test
    @DisplayName("Should log account ID without exposing account number or digit")
    void shouldSanitizeInactiveAccountLog() {
      SavingsAccount account = savingsAccount(
          101L,
          SENSITIVE_ACCOUNT_NUMBER,
          SENSITIVE_ACCOUNT_DIGIT
      );

      String sensitiveMessage = "Sensitive inactive account detail";

      givenAccounts(account);

      when(dailyYieldService.processDailyYieldForDate(
          account.getAccountNumber(),
          account.getDigit(),
          TODAY
      )).thenThrow(
          new AccountIsNotActiveException(sensitiveMessage)
      );

      scheduler.processDailyYields();

      List<ILoggingEvent> infoEvents =
          DailyYieldSchedulerTests.this.eventsAt(Level.INFO).stream()
              .filter(event ->
                  event.getFormattedMessage().startsWith(
                      "Daily yield recovery stopped for inactive"
                  )
              )
              .toList();

      assertEquals(
          1,
          infoEvents.size(),
          "The inactive account should generate one informational log."
      );

      ILoggingEvent event = infoEvents.getFirst();

      assertTrue(
          event.getFormattedMessage().contains("accountId=101")
      );

      assertTrue(
          event.getFormattedMessage().contains(TODAY.toString())
      );

      DailyYieldSchedulerTests.this.assertSanitizedLog(
          event,
          account.getAccountNumber(),
          account.getDigit(),
          sensitiveMessage
      );

      verifyTodayYieldCall(account);
    }

    @Test
    @DisplayName("Should not expose exception details when account processing fails")
    void shouldSanitizeAccountProcessingFailureLog() {
      SavingsAccount account = savingsAccount(
          101L,
          SENSITIVE_ACCOUNT_NUMBER,
          SENSITIVE_ACCOUNT_DIGIT
      );

      givenAccounts(account);

      when(dailyYieldService.processDailyYieldForDate(
          account.getAccountNumber(),
          account.getDigit(),
          TODAY
      )).thenThrow(
          new IllegalStateException(SENSITIVE_EXCEPTION_MESSAGE)
      );

      scheduler.processDailyYields();

      List<ILoggingEvent> errors =
          DailyYieldSchedulerTests.this.eventsAt(Level.ERROR).stream()
              .filter(event ->
                  event.getFormattedMessage().startsWith(
                      "Daily yield recovery stopped for savings account"
                  )
              )
              .toList();

      assertEquals(
          1,
          errors.size(),
          "The account processing failure should generate one error."
      );

      ILoggingEvent event = errors.getFirst();

      assertTrue(
          event.getFormattedMessage().contains("accountId=101")
      );

      assertTrue(
          event.getFormattedMessage().contains(TODAY.toString())
      );

      assertTrue(
          event.getFormattedMessage().contains(
              "exceptionType=IllegalStateException"
          )
      );

      DailyYieldSchedulerTests.this.assertSanitizedLog(
          event,
          account.getAccountNumber(),
          account.getDigit(),
          SENSITIVE_EXCEPTION_MESSAGE
      );

      verifyTodayYieldCall(account);
    }

    @Test
    @DisplayName("Should not expose exception details during transient retries")
    void shouldSanitizeTransientRetryLog() {
      SavingsAccount account = savingsAccount(
          101L,
          SENSITIVE_ACCOUNT_NUMBER,
          SENSITIVE_ACCOUNT_DIGIT
      );

      givenAccounts(account);

      when(dailyYieldService.processDailyYieldForDate(
          account.getAccountNumber(),
          account.getDigit(),
          TODAY
      ))
          .thenThrow(
              new PessimisticLockingFailureException(
                  SENSITIVE_EXCEPTION_MESSAGE
              )
          )
          .thenReturn(DailyYieldProcessingResult.APPLIED);

      scheduler.processDailyYields();

      List<ILoggingEvent> warnings =
          DailyYieldSchedulerTests.this.eventsAt(Level.WARN);

      assertEquals(
          1,
          warnings.size(),
          "The transient failure should generate one warning."
      );

      ILoggingEvent warning = warnings.getFirst();

      assertTrue(
          warning.getFormattedMessage().contains("accountId=101")
      );

      assertTrue(
          warning.getFormattedMessage().contains(TODAY.toString())
      );

      assertTrue(
          warning.getFormattedMessage().contains("Attempt 1/3")
      );

      assertTrue(
          warning.getFormattedMessage().contains(
              "exceptionType=PessimisticLockingFailureException"
          )
      );

      DailyYieldSchedulerTests.this.assertSanitizedLog(
          warning,
          account.getAccountNumber(),
          account.getDigit(),
          SENSITIVE_EXCEPTION_MESSAGE
      );

      verify(dailyYieldService, times(2)).processDailyYieldForDate(
          account.getAccountNumber(),
          account.getDigit(),
          TODAY
      );
    }

    @Test
    @DisplayName("Should not expose exception details when processing is interrupted")
    void shouldSanitizeInterruptionLog() {
      SavingsAccount account = savingsAccount(
          101L,
          SENSITIVE_ACCOUNT_NUMBER,
          SENSITIVE_ACCOUNT_DIGIT
      );

      givenFirstBatch(account);

      when(dailyYieldService.processDailyYieldForDate(
          account.getAccountNumber(),
          account.getDigit(),
          TODAY
      )).thenThrow(
          new PessimisticLockingFailureException(
              SENSITIVE_EXCEPTION_MESSAGE
          )
      );

      try {
        Thread.currentThread().interrupt();

        scheduler.processDailyYields();

      } finally {
        boolean interrupted = Thread.interrupted();

        assertTrue(
            interrupted,
            "The scheduler should restore the interrupt flag."
        );
      }

      List<ILoggingEvent> warnings =
          DailyYieldSchedulerTests.this.eventsAt(Level.WARN);

      assertEquals(
          2,
          warnings.size(),
          "The retry and interruption should generate two warnings."
      );

      ILoggingEvent retryWarning = warnings.get(0);
      ILoggingEvent interruptionWarning = warnings.get(1);

      assertTrue(
          retryWarning.getFormattedMessage().contains("accountId=101")
      );

      assertTrue(
          retryWarning.getFormattedMessage().contains(
              "exceptionType=PessimisticLockingFailureException"
          )
      );

      assertTrue(
          interruptionWarning.getFormattedMessage().contains("accountId=101")
      );

      assertTrue(
          interruptionWarning.getFormattedMessage().contains(
              "exceptionType=InterruptedException"
          )
      );

      DailyYieldSchedulerTests.this.assertSanitizedLog(
          retryWarning,
          account.getAccountNumber(),
          account.getDigit(),
          SENSITIVE_EXCEPTION_MESSAGE
      );

      DailyYieldSchedulerTests.this.assertSanitizedLog(
          interruptionWarning,
          account.getAccountNumber(),
          account.getDigit(),
          SENSITIVE_EXCEPTION_MESSAGE
      );

      verify(dailyYieldService, times(1)).processDailyYieldForDate(
          account.getAccountNumber(),
          account.getDigit(),
          TODAY
      );
    }
  }

  @Nested
  @DisplayName("Pending date recovery")
  class PendingDateRecovery {

    @Test
    @DisplayName("Should process pending dates in chronological order")
    void shouldProcessPendingDatesInChronologicalOrder() {
      SavingsAccount account = savingsAccount(
          1L, "00001", "1"
      );

      ReflectionTestUtils.setField(
          account,
          "lastYieldProcessedDate",
          TODAY.minusDays(3)
      );

      givenAccounts(account);

      LocalDate firstDate = TODAY.minusDays(2);
      LocalDate secondDate = TODAY.minusDays(1);

      givenYieldResult(
          account,
          firstDate,
          DailyYieldProcessingResult.APPLIED
      );

      givenYieldResult(
          account,
          secondDate,
          DailyYieldProcessingResult.APPLIED
      );

      givenYieldResult(
          account,
          TODAY,
          DailyYieldProcessingResult.APPLIED
      );

      scheduler.processDailyYields();

      InOrder inOrder = inOrder(dailyYieldService);

      inOrder.verify(dailyYieldService).processDailyYieldForDate(
          account.getAccountNumber(),
          account.getDigit(),
          firstDate
      );

      inOrder.verify(dailyYieldService).processDailyYieldForDate(
          account.getAccountNumber(),
          account.getDigit(),
          secondDate
      );

      inOrder.verify(dailyYieldService).processDailyYieldForDate(
          account.getAccountNumber(),
          account.getDigit(),
          TODAY
      );

      verifyBatchLookups(1L);

      verifyNoMoreInteractions(accountRepository, dailyYieldService);
    }
  }

  @Nested
  @DisplayName("Run audit recording")
  class RunAuditRecording {

    @Test
    @DisplayName("Should record a successfully completed run")
    void shouldRecordCompletedRun() {
      SavingsAccount account = savingsAccount(
          1L, "00001", "1"
      );

      givenAccounts(account);

      givenYieldResult(
          account,
          TODAY,
          DailyYieldProcessingResult.APPLIED
      );

      scheduler.processDailyYields();

      verify(auditTrailRecorder).recordYieldRun(
          TODAY,
          AuditOutcome.SUCCESS,
          DailyYieldRunStatus.COMPLETED.name()
      );
    }

    @Test
    @DisplayName("Should record a completed run with failures")
    void shouldRecordCompletedRunWithFailures() {
      SavingsAccount account = savingsAccount(
          1L, "00001", "1"
      );

      givenAccounts(account);

      when(dailyYieldService.processDailyYieldForDate(
          account.getAccountNumber(),
          account.getDigit(),
          TODAY
      )).thenThrow(
          new IllegalStateException("Simulated processing failure")
      );

      scheduler.processDailyYields();

      verify(auditTrailRecorder).recordYieldRun(
          TODAY,
          AuditOutcome.FAILURE,
          DailyYieldRunStatus.COMPLETED_WITH_FAILURES.name()
      );
    }

    @Test
    @DisplayName("Should record an aborted run")
    void shouldRecordAbortedRun() {
      SavingsAccount account = savingsAccount(
          1L, "00001", "1"
      );

      givenBatchLookupFailure(account);

      givenYieldResult(
          account,
          TODAY,
          DailyYieldProcessingResult.APPLIED
      );

      scheduler.processDailyYields();

      verify(auditTrailRecorder).recordYieldRun(
          TODAY,
          AuditOutcome.FAILURE,
          DailyYieldRunStatus.ABORTED.name()
      );
    }

    @Test
    @DisplayName("Should record an aborted run even when no accounts were attempted")
    void shouldRecordAbortedRunWithoutAttempts() {
      when(accountRepository.findNextSavingsAccountsByStatus(
          eq(AccountStatus.ACTIVE),
          eq(0L),
          any(Pageable.class)
      )).thenThrow(
          new IllegalStateException("Simulated batch lookup failure")
      );

      scheduler.processDailyYields();

      verify(auditTrailRecorder).recordYieldRun(
          TODAY,
          AuditOutcome.FAILURE,
          DailyYieldRunStatus.ABORTED.name()
      );

      verifyNoInteractions(dailyYieldService);
    }

    @Test
    @DisplayName("Should not record a run when there are no pending dates")
    void shouldNotRecordRunWhenThereAreNoPendingDates() {
      SavingsAccount account = savingsAccount(
          1L, "00001", "1"
      );

      ReflectionTestUtils.setField(
          account,
          "lastYieldProcessedDate",
          TODAY
      );

      givenAccounts(account);

      scheduler.processDailyYields();

      verifyBatchLookups(1L);

      verifyNoInteractions(dailyYieldService, auditTrailRecorder);
    }
  }

  @Nested
  @DisplayName("Correlation ID")
  class CorrelationId {

    @Test
    @DisplayName("Should use the same correlation ID for yield processing and run audit")
    void shouldUseSameCorrelationIdForYieldProcessingAndRunAudit() {
      SavingsAccount account = savingsAccount(
          1L, "00001", "1"
      );

      givenAccounts(account);

      UUID previousCorrelationId = UUID.randomUUID();
      CorrelationIdContext.set(previousCorrelationId);

      AtomicReference<UUID> processingCorrelationId =
          new AtomicReference<>();

      AtomicReference<UUID> runAuditCorrelationId =
          new AtomicReference<>();

      when(dailyYieldService.processDailyYieldForDate(
          account.getAccountNumber(),
          account.getDigit(),
          TODAY
      )).thenAnswer(invocation -> {
        processingCorrelationId.set(
            CorrelationIdContext.current()
        );

        return DailyYieldProcessingResult.APPLIED;
      });

      doAnswer(invocation -> {
        runAuditCorrelationId.set(
            CorrelationIdContext.current()
        );

        return null;
      }).when(auditTrailRecorder).recordYieldRun(
          TODAY,
          AuditOutcome.SUCCESS,
          DailyYieldRunStatus.COMPLETED.name()
      );

      scheduler.processDailyYields();

      UUID correlationId = processingCorrelationId.get();

      assertNotNull(
          correlationId,
          "The scheduler should set a correlation ID before processing yields."
      );

      assertNotEquals(
          previousCorrelationId,
          correlationId,
          "The scheduler should generate its own correlation ID."
      );

      assertEquals(
          correlationId,
          runAuditCorrelationId.get(),
          "The run audit event should use the same correlation ID."
      );

      assertEquals(
          previousCorrelationId,
          CorrelationIdContext.current(),
          "The scheduler should restore the previous correlation ID."
      );
    }
  }

  private List<ILoggingEvent> eventsAt(Level level) {
    return logAppender.list.stream()
        .filter(event -> event.getLevel().equals(level))
        .toList();
  }

  private void assertSanitizedLog(
      ILoggingEvent event,
      String... sensitiveValues
  ) {
    String message = event.getFormattedMessage();

    assertNull(
        event.getThrowableProxy(),
        "The log must not contain an exception stack trace."
    );

    for (String sensitiveValue : sensitiveValues) {
      assertFalse(
          message.contains(sensitiveValue),
          "The log must not expose sensitive value: " + sensitiveValue
      );
    }
  }

  private void givenFirstBatch(SavingsAccount... accounts) {
    when(accountRepository.findNextSavingsAccountsByStatus(
        eq(AccountStatus.ACTIVE),
        eq(0L),
        any(Pageable.class)
    )).thenReturn(List.of(accounts));
  }

  private void givenAccounts(SavingsAccount... accounts) {
    givenFirstBatch(accounts);

    if (accounts.length == 0) {
      return;
    }

    long lastId = accounts[accounts.length - 1].getId();

    when(accountRepository.findNextSavingsAccountsByStatus(
        eq(AccountStatus.ACTIVE),
        eq(lastId),
        any(Pageable.class)
    )).thenReturn(List.of());
  }

  private void givenBatchLookupFailure(SavingsAccount... accounts) {
    givenFirstBatch(accounts);

    long lastId = accounts[accounts.length - 1].getId();

    when(accountRepository.findNextSavingsAccountsByStatus(
        eq(AccountStatus.ACTIVE),
        eq(lastId),
        any(Pageable.class)
    )).thenThrow(
        new IllegalStateException("Simulated batch lookup failure")
    );
  }

  private void givenYieldResult(
      SavingsAccount account,
      LocalDate referenceDate,
      DailyYieldProcessingResult result
  ) {
    when(dailyYieldService.processDailyYieldForDate(
        account.getAccountNumber(),
        account.getDigit(),
        referenceDate
    )).thenReturn(result);
  }

  private void verifyTodayYieldCall(SavingsAccount account) {
    verify(dailyYieldService).processDailyYieldForDate(
        account.getAccountNumber(),
        account.getDigit(),
        TODAY
    );
  }

  private void verifyBatchLookups(long... afterIds) {
    verify(accountRepository).findNextSavingsAccountsByStatus(
        AccountStatus.ACTIVE,
        0L,
        PageRequest.of(0, 100)
    );

    for (long afterId : afterIds) {
      verify(accountRepository).findNextSavingsAccountsByStatus(
          AccountStatus.ACTIVE,
          afterId,
          PageRequest.of(0, 100)
      );
    }
  }

  private static SavingsAccount savingsAccount(
      Long id,
      String accountNumber,
      String digit
  ) {
    SavingsAccount account = SavingsAccount.create(
        null,
        accountNumber,
        digit,
        TODAY.minusDays(1)
    );

    ReflectionTestUtils.setField(account, "id", id);

    return account;
  }
}
