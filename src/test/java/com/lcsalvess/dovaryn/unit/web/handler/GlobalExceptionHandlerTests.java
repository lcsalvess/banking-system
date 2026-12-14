package com.lcsalvess.dovaryn.unit.web.handler;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.lcsalvess.dovaryn.exception.address.AddressProviderUnavailableException;
import com.lcsalvess.dovaryn.exception.base.BusinessException;
import com.lcsalvess.dovaryn.exception.database.DatabaseConstraint;
import com.lcsalvess.dovaryn.exception.messages.ApiErrorMessages;
import com.lcsalvess.dovaryn.exception.security.RateLimitExceededException;
import com.lcsalvess.dovaryn.exception.security.RateLimitOperation;
import com.lcsalvess.dovaryn.exception.security.RateLimitScope;
import com.lcsalvess.dovaryn.exception.user.InvalidCurrentPasswordException;
import com.lcsalvess.dovaryn.exception.user.PasswordUnchangedException;
import com.lcsalvess.dovaryn.support.config.WebMvcTestExceptionHandlerConfig;
import com.lcsalvess.dovaryn.support.config.WebMvcTestSecurityConfig;
import com.lcsalvess.dovaryn.web.handler.GlobalExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.authentication.AuthenticationExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.authorization.AuthorizationExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.business.BusinessExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.database.DataIntegrityExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.database.DatabaseExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.infrastructure.InfrastructureExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.unexpected.UnexpectedExceptionHandler;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Valid;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.postgresql.util.PSQLException;
import org.postgresql.util.PSQLState;
import org.postgresql.util.ServerErrorMessage;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.MethodParameter;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = GlobalExceptionHandlerTests.TestController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({
    WebMvcTestSecurityConfig.class,
    WebMvcTestExceptionHandlerConfig.class,
    GlobalExceptionHandler.class,
    GlobalExceptionHandlerTests.TestController.class
})
class GlobalExceptionHandlerTests {

  private static final String THROW_URL = "/__test/throw";

  private static final ValidatorFactory VALIDATOR_FACTORY =
      Validation.buildDefaultValidatorFactory();

  private static final Validator VALIDATOR =
      VALIDATOR_FACTORY.getValidator();

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private TestController testController;

  @BeforeEach
  void clearConfiguredException() {
    testController.clearThrowable();
  }

  @AfterAll
  static void closeValidatorFactory() {
    VALIDATOR_FACTORY.close();
  }

  @Nested
  @DisplayName("Authentication")
  class AuthenticationTests {

    @Test
    void shouldReturnUnauthorizedWhenCredentialsAreInvalid()
        throws Exception {

      performThrowing(new BadCredentialsException("Sensitive detail"))
          .andExpect(status().isUnauthorized())
          .andExpect(jsonPath("$.status").value(401))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.INVALID_CREDENTIALS))
          .andExpect(content().string(
              not(containsString("Sensitive detail"))
          ));
    }

    @Test
    void shouldReturnUnauthorizedWhenAuthenticationFails()
        throws Exception {

      performThrowing(
          new InsufficientAuthenticationException("Internal auth detail")
      )
          .andExpect(status().isUnauthorized())
          .andExpect(jsonPath("$.status").value(401))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.AUTHENTICATION_FAILED))
          .andExpect(content().string(
              not(containsString("Internal auth detail"))
          ));
    }

    @Test
    void shouldReturnServiceUnavailableWhenAuthenticationFailsBecauseOfDatabase()
        throws Exception {

      performThrowing(
          new InternalAuthenticationServiceException(
              "Sensitive connection detail",
              new DataAccessResourceFailureException(
                  "Sensitive connection detail"
              )
          )
      )
          .andExpect(status().isServiceUnavailable())
          .andExpect(jsonPath("$.status").value(503))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.DATABASE_TEMPORARILY_UNAVAILABLE))
          .andExpect(content().string(
              not(containsString("Sensitive connection detail"))
          ));
    }

    @Test
    void shouldReturnServiceUnavailableWhenAuthenticationFailsBecauseOfTransaction()
        throws Exception {

      performThrowing(
          new AuthenticationServiceException(
              "Sensitive transaction detail",
              new CannotCreateTransactionException(
                  "Sensitive transaction detail"
              )
          )
      )
          .andExpect(status().isServiceUnavailable())
          .andExpect(jsonPath("$.status").value(503))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.DATABASE_TEMPORARILY_UNAVAILABLE))
          .andExpect(content().string(
              not(containsString("Sensitive transaction detail"))
          ));
    }

    @Test
    void shouldReturnInternalServerErrorWhenAuthenticationFailsForUnknownReason()
        throws Exception {

      performThrowing(
          new AuthenticationServiceException("Internal auth detail")
      )
          .andExpect(status().isInternalServerError())
          .andExpect(jsonPath("$.status").value(500))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.INTERNAL_SERVER_ERROR))
          .andExpect(content().string(
              not(containsString("Internal auth detail"))
          ));
    }

    @Test
    void shouldLogAuthenticationDatabaseFailureWithoutSensitiveDetails()
        throws Exception {

      assertSanitizedHandlerLog(
          new InternalAuthenticationServiceException(
              "Sensitive connection detail",
              new DataAccessResourceFailureException(
                  "Sensitive connection detail"
              )
          ),
          "Authentication unavailable: database failure.",
          "InternalAuthenticationServiceException",
          "DataAccessResourceFailureException",
          "Sensitive connection detail"
      );
    }

    @Test
    void shouldLogUnknownAuthenticationFailureWithoutSensitiveDetails()
        throws Exception {

      assertSanitizedHandlerLog(
          new AuthenticationServiceException("Sensitive authentication detail"),
          "Authentication failed due to an internal error.",
          "AuthenticationServiceException",
          "none",
          "Sensitive authentication detail"
      );
    }
  }

  @Nested
  @DisplayName("Rate limiting")
  class RateLimitTests {

    @ParameterizedTest
    @EnumSource(
        value = RateLimitScope.class,
        mode = EnumSource.Mode.EXCLUDE,
        names = "USER_ID"
    )
    void shouldReturnTooManyRequestsWithRetryAfterWhenLoginRateLimitIsExceeded(
        RateLimitScope scope
    ) throws Exception {

      performThrowing(
          new RateLimitExceededException(
              42L,
              RateLimitOperation.LOGIN,
              scope
          )
      )
          .andExpect(status().isTooManyRequests())
          .andExpect(header().string(HttpHeaders.RETRY_AFTER, "42"))
          .andExpect(jsonPath("$.status").value(429))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.LOGIN_RATE_LIMIT_EXCEEDED))
          .andExpect(content().string(
              not(containsString(scope.name()))
          ));
    }

    @Test
    void shouldReturnPasswordChangeMessageWhenPasswordChangeRateLimitIsExceeded()
        throws Exception {

      performThrowing(
          new RateLimitExceededException(
              42L,
              RateLimitOperation.PASSWORD_CHANGE,
              RateLimitScope.USER_ID
          )
      )
          .andExpect(status().isTooManyRequests())
          .andExpect(header().string(HttpHeaders.RETRY_AFTER, "42"))
          .andExpect(jsonPath("$.status").value(429))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.PASSWORD_CHANGE_RATE_LIMIT_EXCEEDED))
          .andExpect(content().string(
              not(containsString(RateLimitOperation.PASSWORD_CHANGE.name()))
          ));
    }

    @Test
    void shouldReturnAtLeastOneSecondInRetryAfterWhenWaitIsNotPositive()
        throws Exception {

      performThrowing(
          new RateLimitExceededException(
              0L,
              RateLimitOperation.LOGIN,
              RateLimitScope.CLIENT_IP
          )
      )
          .andExpect(status().isTooManyRequests())
          .andExpect(header().string(HttpHeaders.RETRY_AFTER, "1"));
    }
  }

  @Nested
  @DisplayName("Authorization")
  class AuthorizationTests {

    @Test
    void shouldReturnForbiddenWhenAccessIsDenied()
        throws Exception {

      performThrowing(
          new AccessDeniedException("Sensitive authorization detail")
      )
          .andExpect(status().isForbidden())
          .andExpect(jsonPath("$.status").value(403))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.ACCESS_DENIED_RESOURCE))
          .andExpect(content().string(
              not(containsString("Sensitive authorization detail"))
          ));
    }
  }

  @Nested
  @DisplayName("Business rules")
  class BusinessRuleTests {

    @Test
    void shouldReturnStatusAndMessageDefinedByBusinessException()
        throws Exception {

      performThrowing(
          new TestBusinessException(
              "Operação de negócio inválida.",
              HttpStatus.UNPROCESSABLE_CONTENT
          )
      )
          .andExpect(status().isUnprocessableContent())
          .andExpect(jsonPath("$.status").value(422))
          .andExpect(jsonPath("$.message")
              .value("Operação de negócio inválida."));
    }
  }

  @Nested
  @DisplayName("Data integrity")
  class DataIntegrityTests {

    @ParameterizedTest
    @MethodSource("knownConstraintCases")
    void shouldReturnConflictWhenKnownConstraintIsViolated(
        DatabaseConstraint constraint,
        String expectedMessage
    ) throws Exception {

      var cause = new org.hibernate.exception.ConstraintViolationException(
          "Duplicate key",
          null,
          constraint.getConstraintName()
      );

      DataIntegrityViolationException exception =
          new DataIntegrityViolationException(
              "Database detail",
              cause
          );

      performThrowing(exception)
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.status").value(409))
          .andExpect(jsonPath("$.message").value(expectedMessage));
    }

    static Stream<Arguments> knownConstraintCases() {
      return Stream.of(
          Arguments.of(
              DatabaseConstraint.CLIENT_EMAIL_UNIQUE,
              ApiErrorMessages.CLIENT_EMAIL_ALREADY_EXISTS
          ),
          Arguments.of(
              DatabaseConstraint.CLIENT_CPF_UNIQUE,
              ApiErrorMessages.CLIENT_CPF_ALREADY_EXISTS
          ),
          Arguments.of(
              DatabaseConstraint.USER_USERNAME_UNIQUE,
              ApiErrorMessages.USERNAME_ALREADY_EXISTS
          ),
          Arguments.of(
              DatabaseConstraint.USER_EMAIL_UNIQUE,
              ApiErrorMessages.USER_EMAIL_ALREADY_EXISTS
          ),
          Arguments.of(
              DatabaseConstraint.SYSTEM_MIGRATION_USER_INACTIVE,
              ApiErrorMessages.SYSTEM_USER_CANNOT_BE_REACTIVATED
          ),
          Arguments.of(
              DatabaseConstraint.USER_USERNAME_RESERVED,
              ApiErrorMessages.RESERVED_USERNAME
          ),
          Arguments.of(
              DatabaseConstraint.ACCOUNT_CLIENT_TYPE_ACTIVE_UNIQUE,
              ApiErrorMessages.ACTIVE_ACCOUNT_ALREADY_EXISTS
          ),
          Arguments.of(
              DatabaseConstraint.ACCOUNT_BALANCE_MAX,
              ApiErrorMessages.BALANCE_LIMIT_EXCEEDED
          )
      );
    }

    @Test
    void shouldReturnInternalServerErrorWhenConstraintIsUnknown()
        throws Exception {

      var cause = new org.hibernate.exception.ConstraintViolationException(
          "Unknown constraint",
          null,
          "uk_unknown_constraint"
      );

      performThrowing(
          new DataIntegrityViolationException(
              "Sensitive database detail",
              cause
          )
      )
          .andExpect(status().isInternalServerError())
          .andExpect(jsonPath("$.status").value(500))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.DATABASE_INTEGRITY_ERROR))
          .andExpect(content().string(
              not(containsString("Sensitive database detail"))
          ));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("unknownConstraintLogCases")
    void shouldLogOnlySqlStateAndConstraintWhenConstraintIsUnknown(
        String description,
        Throwable cause,
        String expectedLogMessage
    ) throws Exception {

      List<ILoggingEvent> events = captureHandlerLogs(() ->
          performThrowing(
              new DataIntegrityViolationException(
                  "Sensitive database detail",
                  cause
              )
          )
              .andExpect(status().isInternalServerError())
              .andExpect(jsonPath("$.message")
                  .value(ApiErrorMessages.DATABASE_INTEGRITY_ERROR))
              .andExpect(content().string(
                  not(containsString("Sensitive database detail"))
              ))
      );

      ILoggingEvent event = events.stream()
          .filter(e -> e.getFormattedMessage()
              .startsWith("Data integrity violation"))
          .findFirst()
          .orElseThrow(() -> new AssertionError(
              "Expected a data integrity warning to be logged."
          ));

      assertEquals(expectedLogMessage, event.getFormattedMessage());

      // The exception itself is never logged because its detail contains row values.
      assertNull(event.getThrowableProxy());
    }

    static Stream<Arguments> unknownConstraintLogCases() {
      return Stream.of(
          Arguments.of(
              "Hibernate violation with SQLState and constraint",
              new org.hibernate.exception.ConstraintViolationException(
                  "Unknown constraint",
                  new SQLException("reason", "23505"),
                  "uk_unknown_constraint"
              ),
              "Data integrity violation: sqlState=23505, "
                  + "constraint=uk_unknown_constraint"
          ),
          Arguments.of(
              "Hibernate violation whose SQLException has no SQLState",
              new org.hibernate.exception.ConstraintViolationException(
                  "Unknown constraint",
                  new SQLException("reason"),
                  "uk_unknown_constraint"
              ),
              "Data integrity violation: sqlState=unknown, "
                  + "constraint=uk_unknown_constraint"
          ),
          Arguments.of(
              "Hibernate violation without name wrapping a PostgreSQL error",
              new org.hibernate.exception.ConstraintViolationException(
                  "Unknown constraint",
                  postgresViolation("uk_from_postgres"),
                  null
              ),
              "Data integrity violation: sqlState=23505, "
                  + "constraint=uk_from_postgres"
          ),
          Arguments.of(
              "PostgreSQL error with constraint",
              postgresViolation("uk_from_postgres"),
              "Data integrity violation: sqlState=23505, "
                  + "constraint=uk_from_postgres"
          ),
          Arguments.of(
              "PostgreSQL error without constraint field",
              postgresViolation(null),
              "Data integrity violation: sqlState=23505, "
                  + "constraint=unknown"
          ),
          Arguments.of(
              "PostgreSQL error without server error message",
              new PSQLException(
                  "No server message",
                  PSQLState.UNEXPECTED_ERROR
              ),
              "Data integrity violation: sqlState="
                  + PSQLState.UNEXPECTED_ERROR.getState()
                  + ", constraint=unknown"
          ),
          Arguments.of(
              "Plain SQLException without SQLState",
              new SQLException("no state"),
              "Data integrity violation: sqlState=unknown, "
                  + "constraint=unknown"
          )
      );
    }
  }

  @Nested
  @DisplayName("Request body validation")
  class RequestBodyValidationTests {

    @Test
    void shouldReturnBadRequestWhenRequestBodyIsInvalid()
        throws Exception {

      mockMvc.perform(post("/__test/validated")
              .contentType(MediaType.APPLICATION_JSON)
              .content(
                  """
                  {
                    "name": "",
                    "age": 12
                  }
                  """))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.status").value(400))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.VALIDATION_ERROR))
          .andExpect(jsonPath("$.errors").exists())
          .andExpect(jsonPath("$.errors.name").exists())
          .andExpect(jsonPath("$.errors.age").exists());
    }

    @Test
    void shouldReturnBadRequestWhenRequestBodyIsMalformed()
        throws Exception {

      mockMvc.perform(post("/__test/validated")
              .contentType(MediaType.APPLICATION_JSON)
              .content("{"))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.status").value(400))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.INVALID_REQUEST_DATA));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("fieldErrorCases")
    void shouldResolveFieldErrorsDeterministically(
        String description,
        List<FieldError> fieldErrors,
        String expectedMessage
    ) throws Exception {

      BindingResult bindingResult = bindingResult();
      fieldErrors.forEach(bindingResult::addError);

      performInvalidArgument(bindingResult)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.status").value(400))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.VALIDATION_ERROR))
          .andExpect(jsonPath("$.errors.name").value(expectedMessage));
    }

    static Stream<Arguments> fieldErrorCases() {
      return Stream.of(
          Arguments.of(
              "required error first: later errors are ignored",
              List.of(
                  nameError("NotBlank", "must not be blank"),
                  nameError("Pattern", "must match the pattern")
              ),
              "must not be blank"
          ),
          Arguments.of(
              "required error last: it replaces earlier errors",
              List.of(
                  nameError("Pattern", "must match the pattern"),
                  nameError("NotBlank", "must not be blank")
              ),
              "must not be blank"
          ),
          Arguments.of(
              "non-required errors are joined",
              List.of(
                  nameError("Pattern", "must match the pattern"),
                  nameError("Size", "size must be at most 5")
              ),
              "must match the pattern; size must be at most 5"
          ),
          Arguments.of(
              "missing default message uses the fallback",
              List.of(nameError("Pattern", null)),
              "Valor inválido"
          )
      );
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("globalErrorCases")
    void shouldReportGlobalErrorsUnderTheObjectName(
        String description,
        String defaultMessage,
        String expectedMessage
    ) throws Exception {

      BindingResult bindingResult = bindingResult();
      bindingResult.reject("PasswordsMatch", defaultMessage);

      performInvalidArgument(bindingResult)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.status").value(400))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.VALIDATION_ERROR))
          .andExpect(jsonPath("$.errors.testRequest")
              .value(expectedMessage));
    }

    static Stream<Arguments> globalErrorCases() {
      return Stream.of(
          Arguments.of(
              "with default message",
              "Passwords do not match",
              "Passwords do not match"
          ),
          Arguments.of(
              "without default message",
              null,
              "Objeto inválido"
          )
      );
    }
  }

  @Nested
  @DisplayName("Constraint violations")
  class ConstraintViolationTests {

    @Test
    void shouldReturnBadRequestWhenNestedConstraintsAreViolated()
        throws Exception {

      Set<ConstraintViolation<?>> violations = new HashSet<>(
          VALIDATOR.validate(
              new TestOuter(
                  new TestInner(""),
                  null
              )
          )
      );

      jakarta.validation.ConstraintViolationException exception =
          new jakarta.validation.ConstraintViolationException(
              "Validation failed",
              violations
          );

      performThrowing(exception)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.status").value(400))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.VALIDATION_ERROR))
          .andExpect(jsonPath("$.errors").exists())
          .andExpect(jsonPath("$.errors.value").exists())
          .andExpect(jsonPath("$.errors.code").exists());
    }
  }

  @Nested
  @DisplayName("Request parameters and routing")
  class RequestParameterAndRoutingTests {

    @Test
    void shouldReturnBadRequestWhenRequiredParameterIsMissing()
        throws Exception {

      mockMvc.perform(get("/__test/required-parameter"))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.status").value(400))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.MISSING_REQUIRED_PARAMETER));
    }

    @Test
    void shouldReturnBadRequestWhenRequiredHeaderIsMissing()
        throws Exception {

      mockMvc.perform(get("/__test/required-header"))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.status").value(400))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.MISSING_REQUIRED_PARAMETER));
    }

    @Test
    void shouldReturnInvalidParameterMessageForOtherBindingExceptions()
        throws Exception {

      performThrowing(new ServletRequestBindingException("Binding failed"))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.status").value(400))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.INVALID_REQUEST_PARAMETER));
    }

    @Test
    void shouldReturnBadRequestWhenParameterHasInvalidType()
        throws Exception {

      mockMvc.perform(get("/__test/type-mismatch")
              .param("id", "not-a-number"))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.status").value(400))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.INVALID_REQUEST_PARAMETER));
    }

    @Test
    void shouldReturnNotFoundWhenResourceDoesNotExist()
        throws Exception {

      mockMvc.perform(get("/__test/does-not-exist"))
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.status").value(404))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.RESOURCE_NOT_FOUND));
    }

    @Test
    void shouldReturnMethodNotAllowedWhenHttpMethodIsUnsupported()
        throws Exception {

      mockMvc.perform(get("/__test/post-only"))
          .andExpect(status().isMethodNotAllowed())
          .andExpect(jsonPath("$.status").value(405))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.METHOD_NOT_ALLOWED));
    }

    @Test
    void shouldReturnUnsupportedMediaTypeWhenContentTypeIsUnsupported()
        throws Exception {

      mockMvc.perform(post("/__test/validated")
              .contentType(MediaType.TEXT_PLAIN)
              .content("invalid content type"))
          .andExpect(status().isUnsupportedMediaType())
          .andExpect(jsonPath("$.status").value(415))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.UNSUPPORTED_MEDIA_TYPE));
    }
  }

  @Nested
  @DisplayName("Infrastructure")
  class InfrastructureTests {

    @Test
    void shouldReturnServiceUnavailableWhenAddressProviderIsUnavailable()
        throws Exception {

      performThrowing(
          new AddressProviderUnavailableException(
              "Sensitive provider detail"
          )
      )
          .andExpect(status().isServiceUnavailable())
          .andExpect(jsonPath("$.status").value(503))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.ADDRESS_PROVIDER_UNAVAILABLE))
          .andExpect(content().string(
              not(containsString("Sensitive provider detail"))
          ));
    }

    @Test
    void shouldLogAddressProviderFailureWithoutSensitiveDetails()
        throws Exception {

      assertSanitizedHandlerLog(
          new AddressProviderUnavailableException(
              "Sensitive provider detail"
          ),
          "Address lookup provider unavailable.",
          "AddressProviderUnavailableException",
          "none",
          "Sensitive provider detail"
      );
    }

    @ParameterizedTest
    @MethodSource("databaseUnavailableExceptions")
    void shouldReturnServiceUnavailableWhenDatabaseIsUnavailable(
        Throwable exception
    ) throws Exception {

      performThrowing(exception)
          .andExpect(status().isServiceUnavailable())
          .andExpect(jsonPath("$.status").value(503))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.DATABASE_TEMPORARILY_UNAVAILABLE))
          .andExpect(content().string(
              not(containsString("Sensitive database detail"))
          ));
    }

    @SuppressWarnings("unused") // Used by @MethodSource.
    static Stream<Throwable> databaseUnavailableExceptions() {
      return Stream.of(
          new DataAccessResourceFailureException("Sensitive database detail"),
          new QueryTimeoutException("Sensitive database detail"),
          new CannotCreateTransactionException("Sensitive database detail")
      );
    }

    @ParameterizedTest
    @MethodSource("databaseUnavailableLogCases")
    void shouldLogDatabaseFailuresWithoutSensitiveDetails(
        Throwable exception,
        String exceptionType
    ) throws Exception {

      assertSanitizedHandlerLog(
          exception,
          "Database unavailable.",
          exceptionType,
          "none",
          "Sensitive database detail"
      );
    }

    @SuppressWarnings("unused") // Used by @MethodSource.
    static Stream<Arguments> databaseUnavailableLogCases() {
      return Stream.of(
          Arguments.of(
              new DataAccessResourceFailureException(
                  "Sensitive database detail"
              ),
              "DataAccessResourceFailureException"
          ),
          Arguments.of(
              new QueryTimeoutException("Sensitive database detail"),
              "QueryTimeoutException"
          ),
          Arguments.of(
              new CannotCreateTransactionException(
                  "Sensitive database detail"
              ),
              "CannotCreateTransactionException"
          )
      );
    }

    @Test
    void shouldReturnServiceUnavailableWhenDatabaseLockCannotBeAcquired()
        throws Exception {

      performThrowing(
          new CannotAcquireLockException(
              "Sensitive database lock detail"
          )
      )
          .andExpect(status().isServiceUnavailable())
          .andExpect(jsonPath("$.status").value(503))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.DATABASE_TEMPORARILY_UNAVAILABLE))
          .andExpect(content().string(
              not(containsString("Sensitive database lock detail"))
          ));
    }

    @Test
    void shouldLogDatabaseLockFailureWithoutSensitiveDetails()
        throws Exception {

      assertSanitizedHandlerLog(
          new CannotAcquireLockException("Sensitive database lock detail"),
          "Could not acquire database lock.",
          "CannotAcquireLockException",
          "none",
          "Sensitive database lock detail"
      );
    }
  }

  @Nested
  @DisplayName("Password change")
  class PasswordChangeTests {

    @ParameterizedTest
    @MethodSource("passwordChangeExceptions")
    void shouldReturnBadRequestWhenPasswordChangeIsRejected(
        BusinessException exception,
        String expectedMessage
    ) throws Exception {

      performThrowing(exception)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.status").value(400))
          .andExpect(jsonPath("$.message").value(expectedMessage));
    }

    @SuppressWarnings("unused") // Used by @MethodSource.
    static Stream<Arguments> passwordChangeExceptions() {
      return Stream.of(
          Arguments.of(
              new InvalidCurrentPasswordException(
                  ApiErrorMessages.INVALID_CURRENT_PASSWORD
              ),
              ApiErrorMessages.INVALID_CURRENT_PASSWORD
          ),
          Arguments.of(
              new PasswordUnchangedException(
                  ApiErrorMessages.PASSWORD_UNCHANGED
              ),
              ApiErrorMessages.PASSWORD_UNCHANGED
          )
      );
    }
  }

  @Nested
  @DisplayName("Unexpected exceptions")
  class UnexpectedExceptionTests {

    @Test
    void shouldReturnInternalServerErrorForUnexpectedException()
        throws Exception {

      performThrowing(
          new IllegalStateException("Sensitive internal detail")
      )
          .andExpect(status().isInternalServerError())
          .andExpect(jsonPath("$.status").value(500))
          .andExpect(jsonPath("$.message")
              .value(ApiErrorMessages.INTERNAL_SERVER_ERROR))
          .andExpect(content().string(
              not(containsString("Sensitive internal detail"))
          ));
    }

    @Test
    void shouldLogRootCauseTypeOfWrappedExceptionsWithoutSensitiveDetails()
        throws Exception {

      assertSanitizedHandlerLog(
          new IllegalStateException(
              "Sensitive wrapper detail",
              new RuntimeException(
                  "Sensitive intermediate detail",
                  new SQLException("Sensitive root detail")
              )
          ),
          "Unexpected error while processing request.",
          "IllegalStateException",
          "SQLException",
          "Sensitive wrapper detail",
          "Sensitive intermediate detail",
          "Sensitive root detail"
      );
    }

    @Test
    void shouldLogUnexpectedExceptionWithoutSensitiveDetails()
        throws Exception {

      assertSanitizedHandlerLog(
          new IllegalStateException("Sensitive internal detail"),
          "Unexpected error while processing request.",
          "IllegalStateException",
          "none",
          "Sensitive internal detail"
      );
    }
  }

  private ResultActions performThrowing(Throwable throwable)
      throws Exception {

    testController.setThrowable(throwable);

    try {
      return mockMvc.perform(get(THROW_URL));
    } finally {
      testController.clearThrowable();
    }
  }

  private ResultActions performInvalidArgument(BindingResult bindingResult)
      throws Exception {

    MethodParameter parameter = new MethodParameter(
        TestController.class.getDeclaredMethod(
            "validated",
            TestRequest.class
        ),
        0
    );

    return performThrowing(
        new MethodArgumentNotValidException(parameter, bindingResult)
    );
  }

  private void assertSanitizedHandlerLog(
      Throwable exception,
      String expectedMessage,
      String exceptionType,
      String rootCauseType,
      String... sensitiveDetails
  ) throws Exception {

    List<ILoggingEvent> events = captureHandlerLogs(() ->
        performThrowing(exception)
    );

    ILoggingEvent event = events.stream()
        .filter(e -> e.getFormattedMessage()
            .startsWith(expectedMessage))
        .findFirst()
        .orElseThrow(() -> new AssertionError(
            "Expected a sanitized exception log to be recorded."
        ));

    String formattedMessage = event.getFormattedMessage();

    assertTrue(formattedMessage.contains(
        "exceptionType=" + exceptionType
    ));

    assertTrue(formattedMessage.contains(
        "rootCauseType=" + rootCauseType
    ));

    for (String sensitiveDetail : sensitiveDetails) {
      assertFalse(formattedMessage.contains(sensitiveDetail));
    }

    // The exception itself must never be attached to the log event.
    assertNull(event.getThrowableProxy());
  }

  private static BindingResult bindingResult() {
    return new BeanPropertyBindingResult(
        new TestRequest(null, null),
        "testRequest"
    );
  }

  private static FieldError nameError(String code, String message) {
    return new FieldError(
        "testRequest",
        "name",
        null,
        false,
        new String[] {code},
        null,
        message
    );
  }

  /**
   * Creates a PostgreSQL exception with SQLState 23505 and an optional
   * constraint name, using the driver's own error representation.
   */
  private static PSQLException postgresViolation(String constraintName) {
    StringBuilder serverError = new StringBuilder()
        .append('S').append("ERROR").append('\0')
        .append('C').append("23505").append('\0')
        .append('M').append("duplicate key value").append('\0');

    if (constraintName != null) {
      serverError.append('n').append(constraintName).append('\0');
    }

    // Terminates the PostgreSQL ErrorResponse fields.
    serverError.append('\0');

    return new PSQLException(new ServerErrorMessage(serverError.toString()));
  }

  private static List<ILoggingEvent> captureHandlerLogs(
      ThrowingAction action
  ) throws Exception {

    List<Logger> handlerLoggers = List.of(
        (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class),
        (Logger) LoggerFactory.getLogger(AuthenticationExceptionHandler.class),
        (Logger) LoggerFactory.getLogger(AuthorizationExceptionHandler.class),
        (Logger) LoggerFactory.getLogger(BusinessExceptionHandler.class),
        (Logger) LoggerFactory.getLogger(DataIntegrityExceptionHandler.class),
        (Logger) LoggerFactory.getLogger(DatabaseExceptionHandler.class),
        (Logger) LoggerFactory.getLogger(InfrastructureExceptionHandler.class),
        (Logger) LoggerFactory.getLogger(UnexpectedExceptionHandler.class)
    );

    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();

    handlerLoggers.forEach(logger -> logger.addAppender(appender));

    try {
      action.run();
      return List.copyOf(appender.list);
    } finally {
      handlerLoggers.forEach(logger -> logger.detachAppender(appender));
      appender.stop();
    }
  }

  @FunctionalInterface
  private interface ThrowingAction {
    void run() throws Exception;
  }

  @SuppressWarnings("unchecked")
  private static <T extends Throwable> void sneakyThrow(
      Throwable throwable
  ) throws T {
    throw (T) throwable;
  }

  private static class TestBusinessException extends BusinessException {

    TestBusinessException(String message, HttpStatus status) {
      super(message, status);
    }
  }

  @RestController
  static class TestController {

    private volatile Throwable configuredThrowable;

    void setThrowable(Throwable throwable) {
      this.configuredThrowable = java.util.Objects.requireNonNull(
          throwable
      );
    }

    void clearThrowable() {
      this.configuredThrowable = null;
    }

    @GetMapping("/__test/throw")
    String throwConfigured() {
      Throwable throwable = configuredThrowable;

      if (throwable == null) {
        throw new IllegalStateException(
            "No exception was configured for this test."
        );
      }

      sneakyThrow(throwable);

      return "unreachable";
    }

    @SuppressWarnings("unused")
    @PostMapping(
        value = "/__test/validated",
        consumes = MediaType.APPLICATION_JSON_VALUE
    )
    String validated(@Valid @RequestBody TestRequest request) {
      return "valid";
    }

    @GetMapping("/__test/required-parameter")
    String requiredParameter(
        @RequestParam("name") String name
    ) {
      return name;
    }

    @GetMapping("/__test/type-mismatch")
    String typeMismatch(
        @RequestParam("id") Integer id
    ) {
      return id.toString();
    }

    @GetMapping("/__test/required-header")
    String requiredHeader(
        @RequestHeader("Idempotency-Key") String key
    ) {
      return key;
    }

    @PostMapping("/__test/post-only")
    String postOnly() {
      return "ok";
    }
  }

  record TestRequest(
      @NotBlank
      @Size(max = 5)
      @Pattern(regexp = "[a-z]+")
      String name,

      @NotNull
      @Min(18)
      Integer age
  ) {
  }

  private record TestInner(
      @NotBlank
      @Size(min = 3)
      @Pattern(regexp = "\\d+")
      String value
  ) {
  }

  private record TestOuter(
      @Valid TestInner inner,

      @NotBlank String code
  ) {
  }
}
