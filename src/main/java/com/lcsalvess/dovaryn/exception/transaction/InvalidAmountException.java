package com.lcsalvess.dovaryn.exception.transaction;

import com.lcsalvess.dovaryn.exception.base.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Signals that a transaction amount is invalid.
 *
 * <p>Represents an HTTP 400 Bad Request response.
 */
public class InvalidAmountException extends BusinessException {

  public InvalidAmountException(String message) {
    super(message, HttpStatus.BAD_REQUEST, "INVALID_AMOUNT");
  }
}
