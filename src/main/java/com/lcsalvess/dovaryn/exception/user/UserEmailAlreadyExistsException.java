package com.lcsalvess.dovaryn.exception.user;

import com.lcsalvess.dovaryn.exception.base.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Signals that the email address is already associated with another user.
 *
 * <p>Represents an HTTP 409 Conflict response.
 */
public class UserEmailAlreadyExistsException extends BusinessException {

  public UserEmailAlreadyExistsException(String message) {
    super(message, HttpStatus.CONFLICT, "USER_EMAIL_ALREADY_EXISTS");
  }
}
