package com.lcsalvess.dovaryn.exception.account;

import com.lcsalvess.dovaryn.exception.base.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Indicates that an operation was attempted on an account that is not active.
 */
public class AccountIsNotActiveException extends BusinessException {

  public AccountIsNotActiveException(String message) {
    super(message, HttpStatus.CONFLICT, "ACCOUNT_IS_NOT_ACTIVE");
  }
}
