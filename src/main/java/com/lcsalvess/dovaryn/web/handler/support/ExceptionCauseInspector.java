package com.lcsalvess.dovaryn.web.handler.support;

import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;

/**
 * Provides utilities for inspecting exception cause chains.
 *
 * <p>Exposes only exception types and classifications, avoiding the
 * propagation of potentially sensitive exception messages.
 */
public final class ExceptionCauseInspector {

  private ExceptionCauseInspector() {
  }

  /**
   * Determines whether an exception chain contains a database-related
   * access or transaction failure.
   *
   * @param throwable the exception to inspect
   * @return {@code true} if a database-related failure is found
   */
  public static boolean isDatabaseFailure(Throwable throwable) {
    for (Throwable cause = throwable;
         cause != null;
         cause = cause.getCause()) {

      if (cause instanceof DataAccessException
          || cause instanceof TransactionException) {
        return true;
      }
    }

    return false;
  }

  /**
   * Returns the simple class name of the deepest exception cause.
   *
   * @param throwable the exception to inspect
   * @return the root cause type, or {@code none} when no nested cause exists
   */
  public static String rootCauseTypeOf(Throwable throwable) {
    Throwable rootCause = NestedExceptionUtils.getRootCause(throwable);

    return rootCause == null
        ? "none"
        : rootCause.getClass().getSimpleName();
  }
}
