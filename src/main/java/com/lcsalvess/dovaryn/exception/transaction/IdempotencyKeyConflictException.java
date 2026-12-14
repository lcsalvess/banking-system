package com.lcsalvess.dovaryn.exception.transaction;

import com.lcsalvess.dovaryn.exception.base.BusinessException;
import com.lcsalvess.dovaryn.exception.messages.ApiErrorMessages;
import org.springframework.http.HttpStatus;

/**
 * Signals a conflict when an idempotency key is reused for a different request.
 *
 * <p>Represents an HTTP 409 Conflict response.
 */
public class IdempotencyKeyConflictException extends BusinessException {

  public IdempotencyKeyConflictException() {
    super(
        ApiErrorMessages.IDEMPOTENCY_KEY_CONFLICT,
        HttpStatus.CONFLICT,
        "IDEMPOTENCY_KEY_CONFLICT"
    );
  }
}
