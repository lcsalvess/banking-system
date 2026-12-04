package com.lcsalvess.bankingsystem.context.correlation;

import java.util.Objects;
import java.util.UUID;
import org.slf4j.MDC;

/**
 * Manages the correlation identifier associated with the current execution thread.
 */
public final class CorrelationIdContext {

  private static final String MDC_KEY = "correlationId";

  private CorrelationIdContext() {
  }

  /**
   * Returns the correlation identifier currently associated with the execution context.
   *
   * @return the current correlation identifier, or null when absent or invalid
   */
  public static UUID current() {
    String correlationId = MDC.get(MDC_KEY);

    if (correlationId == null) {
      return null;
    }

    try {
      return UUID.fromString(correlationId);
    } catch (IllegalArgumentException exception) {
      return null;
    }
  }

  /**
   * Associates a correlation identifier with the current execution context.
   *
   * @param correlationId the correlation identifier to associate
   */
  public static void set(UUID correlationId) {
    Objects.requireNonNull(correlationId, "correlationId");

    MDC.put(MDC_KEY, correlationId.toString());
  }

  /**
   * Removes the correlation identifier from the current execution context.
   */
  public static void clear() {
    MDC.remove(MDC_KEY);
  }

  /**
   * Opens a temporary correlation context, restoring the previous value when closed.
   *
   * @param correlationId the correlation identifier for the temporary context
   * @return a scope that restores the previous correlation identifier
   */
  public static Scope open(UUID correlationId) {
    String previousCorrelationId = MDC.get(MDC_KEY);

    set(correlationId);

    return () -> restore(previousCorrelationId);
  }

  private static void restore(String correlationId) {
    if (correlationId == null) {
      clear();
    } else {
      MDC.put(MDC_KEY, correlationId);
    }
  }

  /**
   * Represents a temporary correlation context.
   */
  @FunctionalInterface
  public interface Scope extends AutoCloseable {

    /**
     * Restores the correlation context that existed before the scope was opened.
     */
    @Override
    void close();
  }
}
