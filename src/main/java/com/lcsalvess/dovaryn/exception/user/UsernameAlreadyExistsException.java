package com.lcsalvess.dovaryn.exception.user;

import com.lcsalvess.dovaryn.exception.base.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Signals that the username is already registered by another user.
 *
 * <p>Represents an HTTP 409 Conflict response.
 */
public class UsernameAlreadyExistsException extends BusinessException {

  public UsernameAlreadyExistsException(String message) {
    super(message, HttpStatus.CONFLICT, "USERNAME_ALREADY_EXISTS");
  }
}
