package com.lcsalvess.dovaryn.exception.pagination;

import com.lcsalvess.dovaryn.exception.base.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Signals that a requested sorting property is invalid or unsupported.
 *
 * <p>Represents an HTTP 400 Bad Request response.
 */
public class InvalidSortPropertyException extends BusinessException {

  public InvalidSortPropertyException(String message) {
    super(message, HttpStatus.BAD_REQUEST, "INVALID_SORT_PROPERTY");
  }
}
