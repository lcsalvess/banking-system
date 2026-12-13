package com.lcsalvess.dovaryn.web.handler.authorization;

import com.lcsalvess.dovaryn.dto.response.exception.ApiErrorResponse;
import com.lcsalvess.dovaryn.exception.messages.ApiErrorMessages;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Handles authorization failures.
 *
 * <p>Converts access-denied exceptions into standardized API responses
 * without exposing internal authorization details.
 */
@Component
public class AuthorizationExceptionHandler {

  private static final Logger log =
      LoggerFactory.getLogger(AuthorizationExceptionHandler.class);

  private final Clock clock;

  public AuthorizationExceptionHandler(Clock clock) {
    this.clock = clock;
  }

  /**
   * Handles authorization failures when the authenticated user lacks
   * the required permissions.
   *
   * @return the standardized forbidden error response
   */
  public ApiErrorResponse handleAuthorizationDenied() {
    log.warn("Access denied: user is not authorized to perform the operation.");

    return ApiErrorResponse.of(
        clock,
        HttpStatus.FORBIDDEN.value(),
        ApiErrorMessages.ACCESS_DENIED_RESOURCE
    );
  }
}
