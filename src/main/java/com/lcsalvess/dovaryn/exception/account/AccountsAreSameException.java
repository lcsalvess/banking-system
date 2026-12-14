package com.lcsalvess.dovaryn.exception.account;

import com.lcsalvess.dovaryn.exception.base.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Indicates that a transfer was requested between the same source and destination account.
 */
public class AccountsAreSameException extends BusinessException {

  public AccountsAreSameException(String message) {
    super(message, HttpStatus.BAD_REQUEST, "ACCOUNTS_ARE_SAME");
  }
}
