package com.lcsalvess.dovaryn.unit.service.audit.recording.event;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.lcsalvess.dovaryn.entity.audit.AuditActorType;
import com.lcsalvess.dovaryn.entity.audit.AuditEntityType;
import com.lcsalvess.dovaryn.entity.audit.AuditEventType;
import com.lcsalvess.dovaryn.entity.audit.AuditOutcome;
import com.lcsalvess.dovaryn.entity.user.User;
import com.lcsalvess.dovaryn.exception.security.RateLimitScope;
import com.lcsalvess.dovaryn.service.audit.recording.event.AuditEventFactory;
import com.lcsalvess.dovaryn.service.audit.recording.event.DetachedAuditRecord;
import java.net.InetAddress;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("Audit event factory")
class AuditEventFactoryTests {

  private static final InetAddress IP = InetAddress.getLoopbackAddress();

  private static final String USERNAME = "john.doe";
  private static final String USERNAME_PSEUDONYM = "username-pseudonym";
  private static final String CLIENT_METHOD = "GET";
  private static final String ENDPOINT = "/api/v1/accounts";
  private static final String FAILURE_REASON = "INVALID_CREDENTIALS";

  private static final LocalDate REFERENCE_DATE =
      LocalDate.of(2026, 12, 13);

  private final AuditEventFactory factory = new AuditEventFactory();

  @Nested
  @DisplayName("Login events")
  class LoginEventTests {

    @Test
    @DisplayName("Should build successful login event")
    void shouldBuildSuccessfulLoginEvent() {
      User user = mock(User.class);
      when(user.getId()).thenReturn(42L);
      when(user.getUsername()).thenReturn(USERNAME);

      DetachedAuditRecord expected = new DetachedAuditRecord(
          AuditEventType.LOGIN_SUCCESS,
          AuditOutcome.SUCCESS,
          AuditActorType.USER,
          42L,
          USERNAME,
          AuditEntityType.AUTHENTICATION,
          USERNAME,
          null,
          IP,
          null,
          null
      );

      assertEquals(expected, factory.loginSuccess(user, IP));
    }

    @Test
    @DisplayName("Should build failed login event")
    void shouldBuildFailedLoginEvent() {
      DetachedAuditRecord expected = new DetachedAuditRecord(
          AuditEventType.LOGIN_FAILURE,
          AuditOutcome.FAILURE,
          AuditActorType.ANONYMOUS,
          null,
          null,
          AuditEntityType.AUTHENTICATION,
          USERNAME_PSEUDONYM,
          FAILURE_REASON,
          IP,
          null,
          null
      );

      assertEquals(
          expected,
          factory.loginFailure(USERNAME_PSEUDONYM, IP, FAILURE_REASON)
      );
    }

    @Test
    @DisplayName("Should build blocked login event")
    void shouldBuildBlockedLoginEvent() {
      DetachedAuditRecord expected = new DetachedAuditRecord(
          AuditEventType.LOGIN_BLOCKED,
          AuditOutcome.DENIED,
          AuditActorType.ANONYMOUS,
          null,
          null,
          AuditEntityType.AUTHENTICATION,
          USERNAME_PSEUDONYM,
          "RATE_LIMIT_CLIENT_IP",
          IP,
          429,
          null
      );

      assertEquals(
          expected,
          factory.loginBlocked(
              USERNAME_PSEUDONYM,
              IP,
              RateLimitScope.CLIENT_IP
          )
      );
    }
  }

  @Nested
  @DisplayName("Yield events")
  class YieldEventTests {

    @ParameterizedTest(name = "Should build yield event with outcome {0}")
    @CsvSource({
        "SUCCESS",
        "FAILURE",
        "DENIED"
    })
    @DisplayName("Should build yield event with the supplied outcome")
    void shouldBuildYieldEventWithSuppliedOutcome(AuditOutcome outcome) {
      DetachedAuditRecord expected = new DetachedAuditRecord(
          AuditEventType.YIELD_RUN,
          outcome,
          AuditActorType.SYSTEM,
          null,
          null,
          AuditEntityType.YIELD_RUN,
          REFERENCE_DATE.toString(),
          FAILURE_REASON,
          null,
          null,
          null
      );

      assertEquals(
          expected,
          factory.yieldRun(REFERENCE_DATE, outcome, FAILURE_REASON)
      );
    }
  }

  @Nested
  @DisplayName("HTTP request events")
  class HttpRequestEventTests {

    @Test
    @DisplayName("Should build HTTP request event for authenticated user")
    void shouldBuildHttpRequestEventForAuthenticatedUser() {
      User actor = mock(User.class);
      when(actor.getId()).thenReturn(42L);
      when(actor.getUsername()).thenReturn(USERNAME);

      UUID correlationId = UUID.randomUUID();

      DetachedAuditRecord expected = new DetachedAuditRecord(
          AuditEventType.HTTP_REQUEST_COMPLETED,
          AuditOutcome.DENIED,
          AuditActorType.USER,
          42L,
          USERNAME,
          AuditEntityType.ENDPOINT,
          CLIENT_METHOD + " " + ENDPOINT,
          "FORBIDDEN",
          IP,
          403,
          correlationId
      );

      assertEquals(
          expected,
          factory.httpRequestCompleted(
              actor,
              CLIENT_METHOD,
              ENDPOINT,
              IP,
              403,
              "FORBIDDEN",
              correlationId
          )
      );
    }

    @Test
    @DisplayName("Should build HTTP request event for anonymous actor")
    void shouldBuildHttpRequestEventForAnonymousActor() {
      UUID correlationId = UUID.randomUUID();

      DetachedAuditRecord expected = new DetachedAuditRecord(
          AuditEventType.HTTP_REQUEST_COMPLETED,
          AuditOutcome.FAILURE,
          AuditActorType.ANONYMOUS,
          null,
          null,
          AuditEntityType.ENDPOINT,
          CLIENT_METHOD + " " + ENDPOINT,
          "HTTP_CLIENT_ERROR",
          IP,
          400,
          correlationId
      );

      assertEquals(
          expected,
          factory.httpRequestCompleted(
              null,
              CLIENT_METHOD,
              ENDPOINT,
              IP,
              400,
              "HTTP_CLIENT_ERROR",
              correlationId
          )
      );
    }

    @ParameterizedTest(name = "Should classify HTTP status {0} as {1}")
    @CsvSource({
        "200, SUCCESS",
        "302, SUCCESS",
        "400, FAILURE",
        "401, DENIED",
        "403, DENIED",
        "429, DENIED",
        "500, FAILURE"
    })
    @DisplayName("Should determine event outcome from HTTP status")
    void shouldDetermineOutcomeFromHttpStatus(
        int httpStatus,
        AuditOutcome expectedOutcome
    ) {
      String reason = AuditEventFactory.httpReasonOf(httpStatus, null);

      DetachedAuditRecord expected = new DetachedAuditRecord(
          AuditEventType.HTTP_REQUEST_COMPLETED,
          expectedOutcome,
          AuditActorType.ANONYMOUS,
          null,
          null,
          AuditEntityType.ENDPOINT,
          CLIENT_METHOD + " " + ENDPOINT,
          reason,
          IP,
          httpStatus,
          null
      );

      assertEquals(
          expected,
          factory.httpRequestCompleted(
              null,
              CLIENT_METHOD,
              ENDPOINT,
              IP,
              httpStatus,
              reason,
              null
          )
      );
    }
  }

  @Nested
  @DisplayName("HTTP reason resolution")
  class HttpReasonTests {

    @ParameterizedTest(name = "Should return null for successful HTTP status {0}")
    @CsvSource({
        "200",
        "201",
        "302",
        "399"
    })
    @DisplayName("Should not assign failure reason to successful responses")
    void shouldNotAssignFailureReasonToSuccessfulResponses(int httpStatus) {
      assertNull(
          AuditEventFactory.httpReasonOf(httpStatus, FAILURE_REASON)
      );
    }

    @ParameterizedTest(name = "Should resolve HTTP status {0} to {1}")
    @CsvSource({
        "401, UNAUTHORIZED",
        "403, FORBIDDEN",
        "429, RATE_LIMIT_EXCEEDED",
        "400, HTTP_CLIENT_ERROR",
        "500, HTTP_SERVER_ERROR",
        "100, HTTP_UNEXPECTED_STATUS"
    })
    @DisplayName("Should resolve default HTTP failure reasons")
    void shouldResolveDefaultHttpFailureReasons(
        int httpStatus,
        String expectedReason
    ) {
      assertEquals(
          expectedReason,
          AuditEventFactory.httpReasonOf(httpStatus, null)
      );
    }

    @Test
    @DisplayName("Should preserve supplied HTTP failure reason")
    void shouldPreserveSuppliedHttpFailureReason() {
      assertEquals(
          FAILURE_REASON,
          AuditEventFactory.httpReasonOf(400, FAILURE_REASON)
      );
    }

    @Test
    @DisplayName("Should use default reason when supplied reason is blank")
    void shouldUseDefaultReasonWhenSuppliedReasonIsBlank() {
      assertEquals(
          "FORBIDDEN",
          AuditEventFactory.httpReasonOf(403, " ")
      );
    }
  }
}
