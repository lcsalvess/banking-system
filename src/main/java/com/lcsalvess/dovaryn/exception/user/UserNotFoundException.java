package com.lcsalvess.dovaryn.exception.user;

import com.lcsalvess.dovaryn.exception.base.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Signals that the requested user could not be found.
 *
 * <p>Represents an HTTP 404 Not Found response.
 */
public class UserNotFoundException extends BusinessException {

  public UserNotFoundException(String message) {
    super(message, HttpStatus.NOT_FOUND, "USER_NOT_FOUND");
  }
}
