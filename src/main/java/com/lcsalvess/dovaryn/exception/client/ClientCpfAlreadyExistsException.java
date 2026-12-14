package com.lcsalvess.dovaryn.exception.client;

import com.lcsalvess.dovaryn.exception.base.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when a client is registered with a CPF that already exists.
 */
public class ClientCpfAlreadyExistsException extends BusinessException {

  public ClientCpfAlreadyExistsException(String message) {
    super(message, HttpStatus.CONFLICT, "CLIENT_CPF_ALREADY_EXISTS");
  }

  public ClientCpfAlreadyExistsException(
      String message,
      Throwable cause
  ) {
    super(
        message,
        HttpStatus.CONFLICT,
        "CLIENT_CPF_ALREADY_EXISTS",
        cause
    );
  }
}
