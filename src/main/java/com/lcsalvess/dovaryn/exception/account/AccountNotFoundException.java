package com.lcsalvess.dovaryn.exception.account;

import com.lcsalvess.dovaryn.exception.base.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Indicates that the requested account could not be found.
 */
public class AccountNotFoundException extends BusinessException {

  public AccountNotFoundException(String message) {
    super(message, HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND");
  }
}
