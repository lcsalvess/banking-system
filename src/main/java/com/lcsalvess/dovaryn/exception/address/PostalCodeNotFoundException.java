package com.lcsalvess.dovaryn.exception.address;

import com.lcsalvess.dovaryn.exception.base.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Signals that the requested postal code could not be found.
 *
 * <p>Represents an HTTP 404 Not Found response.
 */
public class PostalCodeNotFoundException extends BusinessException {

  public PostalCodeNotFoundException(String message) {
    super(message, HttpStatus.NOT_FOUND, "POSTAL_CODE_NOT_FOUND");
  }
}
