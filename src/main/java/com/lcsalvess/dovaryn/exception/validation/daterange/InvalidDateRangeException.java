package com.lcsalvess.dovaryn.exception.validation.daterange;

import com.lcsalvess.dovaryn.exception.base.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Signals that a date range is invalid.
 *
 * <p>Represents an HTTP 400 Bad Request response.
 */
public class InvalidDateRangeException extends BusinessException {

  public InvalidDateRangeException(String message) {
    super(message, HttpStatus.BAD_REQUEST, "INVALID_DATE_RANGE");
  }
}
