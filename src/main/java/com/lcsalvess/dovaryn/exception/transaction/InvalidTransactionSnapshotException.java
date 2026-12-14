package com.lcsalvess.dovaryn.exception.transaction;

import com.lcsalvess.dovaryn.exception.base.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Signals that a transaction query snapshot is invalid.
 *
 * <p>Represents an HTTP 400 Bad Request response.
 */
public class InvalidTransactionSnapshotException extends BusinessException {

  public InvalidTransactionSnapshotException(String message) {
    super(message, HttpStatus.BAD_REQUEST, "INVALID_TRANSACTION_SNAPSHOT");
  }
}
