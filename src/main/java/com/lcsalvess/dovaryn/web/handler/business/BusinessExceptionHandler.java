package com.lcsalvess.dovaryn.web.handler.business;

import com.lcsalvess.dovaryn.dto.response.exception.ApiErrorResponse;
import com.lcsalvess.dovaryn.exception.base.BusinessException;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/**
 * Handles application-specific business exceptions.
 *
 * <p>Preserves the HTTP status and error message defined by the exception.
 */
@Component
public class BusinessExceptionHandler {

  private static final Logger log =
      LoggerFactory.getLogger(BusinessExceptionHandler.class);

  private final Clock clock;

  public BusinessExceptionHandler(Clock clock) {
    this.clock = clock;
  }

  /**
   * Handles application-specific business exceptions.
   *
   * @param exception the business exception containing the response details
   * @return the standardized error response
   */
  public ResponseEntity<ApiErrorResponse> handleBusinessException(
      BusinessException exception) {

    ApiErrorResponse error = ApiErrorResponse.of(
        clock,
        exception.getStatus().value(),
        exception.getMessage()
    );

    log.warn(
        "Business exception: status={}, exceptionType={}",
        exception.getStatus().value(),
        exception.getClass().getSimpleName()
    );

    return ResponseEntity
        .status(exception.getStatus())
        .body(error);
  }
}
