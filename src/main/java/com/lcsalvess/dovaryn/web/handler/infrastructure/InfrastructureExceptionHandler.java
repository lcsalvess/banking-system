package com.lcsalvess.dovaryn.web.handler.infrastructure;

import com.lcsalvess.dovaryn.dto.response.exception.ApiErrorResponse;
import com.lcsalvess.dovaryn.exception.address.AddressProviderUnavailableException;
import com.lcsalvess.dovaryn.exception.messages.ApiErrorMessages;
import com.lcsalvess.dovaryn.web.handler.support.ExceptionCauseInspector;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/**
 * Handles failures caused by unavailable external infrastructure providers.
 *
 * <p>Returns standardized service-unavailable responses without exposing
 * sensitive provider or integration details.
 */
@Component
public class InfrastructureExceptionHandler {

  private static final Logger log =
      LoggerFactory.getLogger(InfrastructureExceptionHandler.class);

  private final Clock clock;

  public InfrastructureExceptionHandler(Clock clock) {
    this.clock = clock;
  }

  /**
   * Handles failures caused by the unavailability of the external address provider.
   *
   * @param exception the address provider availability exception
   * @return the standardized service-unavailable error response
   */
  public ResponseEntity<ApiErrorResponse> handleAddressProviderUnavailable(
      AddressProviderUnavailableException exception) {

    log.error(
        "Address lookup provider unavailable. exceptionType={}, rootCauseType={}",
        exception.getClass().getSimpleName(),
        ExceptionCauseInspector.rootCauseTypeOf(exception)
    );

    return ResponseEntity
        .status(HttpStatus.SERVICE_UNAVAILABLE)
        .body(ApiErrorResponse.of(
            clock,
            HttpStatus.SERVICE_UNAVAILABLE.value(),
            ApiErrorMessages.ADDRESS_PROVIDER_UNAVAILABLE
        ));
  }
}
