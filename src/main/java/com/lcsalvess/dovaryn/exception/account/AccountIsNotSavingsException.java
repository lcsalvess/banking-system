package com.lcsalvess.dovaryn.exception.account;

import com.lcsalvess.dovaryn.exception.base.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Indicates that an operation requiring a savings account was attempted on a different
 * account type.
 */
public class AccountIsNotSavingsException extends BusinessException {

  public AccountIsNotSavingsException(String message) {
    super(message, HttpStatus.CONFLICT, "ACCOUNT_IS_NOT_SAVINGS");
  }
}
