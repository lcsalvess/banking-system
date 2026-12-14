package com.lcsalvess.dovaryn.exception.client;

import com.lcsalvess.dovaryn.exception.base.BusinessException;
import com.lcsalvess.dovaryn.exception.messages.ApiErrorMessages;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when a requested client cannot be found.
 */
public class ClientNotFoundException extends BusinessException {

  public ClientNotFoundException() {
    super(
        ApiErrorMessages.CLIENT_NOT_FOUND,
        HttpStatus.NOT_FOUND,
        "CLIENT_NOT_FOUND"
    );
  }

  public ClientNotFoundException(String message) {
    super(message, HttpStatus.NOT_FOUND, "CLIENT_NOT_FOUND");
  }
}
