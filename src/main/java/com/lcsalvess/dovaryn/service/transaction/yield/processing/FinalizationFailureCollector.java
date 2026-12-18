package com.lcsalvess.dovaryn.service.transaction.yield.processing;

/**
 * Runs independent finalization steps, collecting failures and
 * attaching secondary ones as suppressed exceptions.
 *
 * <p>A {@link VirtualMachineError} takes precedence over previously
 * captured failures and prevents subsequent steps from executing.
 *
 * <p>The original processing error is never captured, preventing
 * self-suppression and circular suppression chains.
 */
public final class FinalizationFailureCollector {

  private final Error processingError;

  private Throwable primary;
  private boolean fatal;

  public FinalizationFailureCollector(Error processingError) {
    this.processingError = processingError;
  }

  /**
   * Executes a step, capturing any RuntimeException or Error it throws.
   * Does nothing after a fatal JVM error has been captured.
   *
   * @param step the finalization step to execute
   */
  public void run(Runnable step) {
    if (fatal) {
      return;
    }

    try {
      step.run();

    } catch (RuntimeException | Error ex) {
      capture(ex);
    }
  }

  /**
   * Attaches the captured failure to the original processing error.
   * Does nothing when there is no processing error or no captured failure.
   */
  public void attachToProcessingError() {
    if (processingError != null && primary != null) {
      addSuppressedIfDistinct(processingError, primary);
    }
  }

  /**
   * Rethrows the captured failure, preserving its original type.
   * Does nothing when no failure was captured.
   */
  public void rethrowIfFailed() {
    if (primary == null) {
      return;
    }

    switch (primary) {
      case Error error -> throw error;
      case RuntimeException runtimeException -> throw runtimeException;
      default -> throw new IllegalStateException(
          "Unsupported finalization failure type: "
              + primary.getClass().getName(),
          primary
      );
    }
  }

  /**
   * Propagates failures according to their precedence.
   *
   * <p>An original VirtualMachineError remains the primary processing
   * failure. A VirtualMachineError raised during finalization takes
   * precedence over a non-fatal processing error.
   */
  public void propagateFailures() {
    if (processingError instanceof VirtualMachineError) {
      attachToProcessingError();
      return;
    }

    if (fatal) {
      if (!(primary instanceof VirtualMachineError fatalFailure)) {
        throw new IllegalStateException(
            "Fatal state without a VirtualMachineError."
        );
      }

      if (processingError != null) {
        addSuppressedIfDistinct(fatalFailure, processingError);
      }

      throw fatalFailure;
    }

    if (processingError != null) {
      attachToProcessingError();
      return;
    }

    rethrowIfFailed();
  }

  /**
   * Adds a secondary failure without attempting self-suppression.
   *
   * @param primary   the original failure
   * @param secondary the additional failure
   */
  @SuppressWarnings("ReferenceEquality")
  static void addSuppressedIfDistinct(
      Throwable primary,
      Throwable secondary
  ) {
    if (primary != secondary) {
      primary.addSuppressed(secondary);
    }
  }

  @SuppressWarnings("ReferenceEquality")
  private void capture(Throwable failure) {
    // Never attach the original processing error to another failure.
    if (failure == processingError) {
      return;
    }

    if (failure instanceof VirtualMachineError) {
      // Fatal JVM errors take precedence over ordinary failures.
      fatal = true;

      if (primary != null) {
        addSuppressedIfDistinct(failure, primary);
      }

      primary = failure;
      return;
    }

    if (primary == null) {
      primary = failure;
    } else {
      addSuppressedIfDistinct(primary, failure);
    }
  }
}
