package com.lcsalvess.dovaryn.exception.account;

import com.lcsalvess.dovaryn.exception.base.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Signals that an account number check digit is invalid.
 *
 * <p>Represents an HTTP 400 Bad Request response.
 */
public class InvalidAccountDigitException extends BusinessException {

  public InvalidAccountDigitException(String message) {
    super(message, HttpStatus.BAD_REQUEST, "INVALID_ACCOUNT_DIGIT");
  }
}
