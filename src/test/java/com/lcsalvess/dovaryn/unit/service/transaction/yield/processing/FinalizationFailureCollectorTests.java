package com.lcsalvess.dovaryn.unit.service.transaction.yield.processing;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.lcsalvess.dovaryn.service.transaction.yield.processing.FinalizationFailureCollector;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

@DisplayName("Finalization failure collector")
class FinalizationFailureCollectorTests {

  @Nested
  @DisplayName("run")
  class Run {

    @Test
    @DisplayName("Should execute every step in order when none fails")
    void shouldExecuteEveryStepInOrderWhenNoneFails() {
      List<String> executed = new ArrayList<>();
      FinalizationFailureCollector collector =
          collectorWithoutProcessingError();

      collector.run(recording(executed, "first"));
      collector.run(recording(executed, "second"));

      assertEquals(List.of("first", "second"), executed);
      assertDoesNotThrow(collector::rethrowIfFailed);
    }

    @Test
    @DisplayName("Should keep executing steps after a RuntimeException")
    void shouldContinueAfterRuntimeException() {
      List<String> executed = new ArrayList<>();
      FinalizationFailureCollector collector =
          collectorWithoutProcessingError();

      collector.run(throwing(new IllegalStateException("Simulated failure")));
      collector.run(recording(executed, "next"));

      assertEquals(List.of("next"), executed);
    }

    @Test
    @DisplayName("Should keep executing steps after a non-fatal Error")
    void shouldContinueAfterNonFatalError() {
      List<String> executed = new ArrayList<>();
      FinalizationFailureCollector collector =
          collectorWithoutProcessingError();

      collector.run(throwing(new AssertionError("Simulated error")));
      collector.run(recording(executed, "next"));

      assertEquals(List.of("next"), executed);
    }

    @Test
    @DisplayName("Should skip remaining steps after a VirtualMachineError")
    void shouldSkipRemainingStepsAfterVirtualMachineError() {
      List<String> executed = new ArrayList<>();
      FinalizationFailureCollector collector =
          collectorWithoutProcessingError();

      collector.run(recording(executed, "before"));
      collector.run(throwing(new OutOfMemoryError("Simulated fatal error")));
      collector.run(recording(executed, "after"));

      assertEquals(List.of("before"), executed);
    }

    @Test
    @DisplayName(
        "Should continue finalization when the original processing error is a VirtualMachineError"
    )
    void shouldContinueWhenProcessingErrorIsVirtualMachineError() {
      OutOfMemoryError processingError =
          new OutOfMemoryError("Simulated processing error");

      List<String> executed = new ArrayList<>();

      FinalizationFailureCollector collector =
          new FinalizationFailureCollector(processingError);

      collector.run(throwing(processingError));
      collector.run(recording(executed, "next"));

      assertEquals(List.of("next"), executed);
    }
  }

  @Nested
  @DisplayName("rethrowIfFailed")
  class RethrowIfFailed {

    @Test
    @DisplayName("Should do nothing when no failure was captured")
    void shouldDoNothingWhenNoFailureWasCaptured() {
      FinalizationFailureCollector collector =
          collectorWithoutProcessingError();

      assertDoesNotThrow(collector::rethrowIfFailed);
    }

    @Test
    @DisplayName("Should rethrow the captured RuntimeException")
    void shouldRethrowCapturedRuntimeException() {
      IllegalStateException failure =
          new IllegalStateException("Simulated failure");
      FinalizationFailureCollector collector =
          collectorWithoutProcessingError();

      collector.run(throwing(failure));

      IllegalStateException thrown = assertThrows(
          IllegalStateException.class,
          collector::rethrowIfFailed
      );

      assertSame(failure, thrown);
      assertEquals(0, thrown.getSuppressed().length);
    }

    @Test
    @DisplayName("Should rethrow the captured Error")
    void shouldRethrowCapturedError() {
      AssertionError failure = new AssertionError("Simulated error");
      FinalizationFailureCollector collector =
          collectorWithoutProcessingError();

      collector.run(throwing(failure));

      AssertionError thrown = assertThrows(
          AssertionError.class,
          collector::rethrowIfFailed
      );

      assertSame(failure, thrown);
      assertEquals(0, thrown.getSuppressed().length);
    }

    @Test
    @DisplayName("Should retain the first failure and suppress the following ones")
    void shouldRetainFirstFailureAndSuppressFollowingOnes() {
      IllegalStateException first =
          new IllegalStateException("First failure");
      IllegalArgumentException second =
          new IllegalArgumentException("Second failure");
      AssertionError third = new AssertionError("Third failure");
      FinalizationFailureCollector collector =
          collectorWithoutProcessingError();

      collector.run(throwing(first));
      collector.run(throwing(second));
      collector.run(throwing(third));

      IllegalStateException thrown = assertThrows(
          IllegalStateException.class,
          collector::rethrowIfFailed
      );

      assertSame(first, thrown);
      assertEquals(2, thrown.getSuppressed().length);
      assertSame(second, thrown.getSuppressed()[0]);
      assertSame(third, thrown.getSuppressed()[1]);
    }

    @Test
    @DisplayName("Should not suppress a failure thrown twice by different steps")
    void shouldNotSelfSuppressSameFailureInstance() {
      IllegalStateException failure =
          new IllegalStateException("Shared failure");
      FinalizationFailureCollector collector =
          collectorWithoutProcessingError();

      collector.run(throwing(failure));
      collector.run(throwing(failure));

      IllegalStateException thrown = assertThrows(
          IllegalStateException.class,
          collector::rethrowIfFailed
      );

      assertSame(failure, thrown);
      assertEquals(0, thrown.getSuppressed().length);
    }

    @Test
    @DisplayName("Should rethrow a VirtualMachineError captured first")
    void shouldRethrowVirtualMachineErrorCapturedFirst() {
      OutOfMemoryError fatal = new OutOfMemoryError("Simulated fatal error");
      FinalizationFailureCollector collector =
          collectorWithoutProcessingError();

      collector.run(throwing(fatal));

      OutOfMemoryError thrown = assertThrows(
          OutOfMemoryError.class,
          collector::rethrowIfFailed
      );

      assertSame(fatal, thrown);
      assertEquals(0, thrown.getSuppressed().length);
    }

    @Test
    @DisplayName("Should promote a VirtualMachineError over earlier failures")
    void shouldPromoteVirtualMachineErrorOverEarlierFailures() {
      IllegalStateException earlier =
          new IllegalStateException("Earlier failure");
      StackOverflowError fatal =
          new StackOverflowError("Simulated fatal error");
      FinalizationFailureCollector collector =
          collectorWithoutProcessingError();

      collector.run(throwing(earlier));
      collector.run(throwing(fatal));

      StackOverflowError thrown = assertThrows(
          StackOverflowError.class,
          collector::rethrowIfFailed
      );

      assertSame(fatal, thrown);
      assertEquals(1, thrown.getSuppressed().length);
      assertSame(earlier, thrown.getSuppressed()[0]);
    }
  }

  @Nested
  @DisplayName("propagateFailures")
  class PropagateFailures {

    @Test
    @DisplayName(
        "Should promote a fatal finalization error over a non-fatal processing error"
    )
    void shouldPromoteFatalFinalizationErrorOverNonFatalProcessingError() {
      AssertionError processingError =
          new AssertionError("Simulated processing error");

      IllegalStateException earlierFailure =
          new IllegalStateException("Earlier finalization failure");

      OutOfMemoryError fatal =
          new OutOfMemoryError("Simulated fatal finalization error");

      FinalizationFailureCollector collector =
          new FinalizationFailureCollector(processingError);

      collector.run(throwing(earlierFailure));
      collector.run(throwing(fatal));

      OutOfMemoryError thrown = assertThrows(
          OutOfMemoryError.class,
          collector::propagateFailures
      );

      assertSame(fatal, thrown);
      assertEquals(2, thrown.getSuppressed().length);
      assertSame(earlierFailure, thrown.getSuppressed()[0]);
      assertSame(processingError, thrown.getSuppressed()[1]);
    }

    @Test
    @DisplayName(
        "Should preserve the original VirtualMachineError during finalization"
    )
    void shouldPreserveOriginalVirtualMachineError() {
      OutOfMemoryError processingError =
          new OutOfMemoryError("Simulated processing error");

      IllegalStateException finalizationFailure =
          new IllegalStateException("Simulated audit failure");

      FinalizationFailureCollector collector =
          new FinalizationFailureCollector(processingError);

      collector.run(throwing(finalizationFailure));

      assertDoesNotThrow(collector::propagateFailures);

      assertEquals(1, processingError.getSuppressed().length);
      assertSame(
          finalizationFailure,
          processingError.getSuppressed()[0]
      );
    }

    @Test
    @DisplayName(
        "Should preserve the original VirtualMachineError when finalization also throws one"
    )
    void shouldPreserveOriginalVirtualMachineErrorWhenFinalizationFailsFatally() {
      OutOfMemoryError processingError =
          new OutOfMemoryError("Original processing error");

      StackOverflowError finalizationError =
          new StackOverflowError("Fatal finalization error");

      FinalizationFailureCollector collector =
          new FinalizationFailureCollector(processingError);

      collector.run(throwing(finalizationError));

      assertDoesNotThrow(collector::propagateFailures);

      assertEquals(1, processingError.getSuppressed().length);
      assertSame(
          finalizationError,
          processingError.getSuppressed()[0]
      );
    }
  }

  @Nested
  @DisplayName("attachToProcessingError")
  class AttachToProcessingError {

    @Test
    @DisplayName("Should attach the captured failure to the processing error")
    void shouldAttachCapturedFailureToProcessingError() {
      AssertionError processingError =
          new AssertionError("Simulated processing error");
      IllegalStateException failure =
          new IllegalStateException("Simulated finalization failure");
      FinalizationFailureCollector collector =
          new FinalizationFailureCollector(processingError);

      collector.run(throwing(failure));
      collector.attachToProcessingError();

      assertEquals(1, processingError.getSuppressed().length);
      assertSame(failure, processingError.getSuppressed()[0]);
    }

    @Test
    @DisplayName("Should attach only the first failure, keeping the others on it")
    void shouldAttachOnlyPrimaryFailure() {
      AssertionError processingError =
          new AssertionError("Simulated processing error");
      IllegalStateException first =
          new IllegalStateException("First failure");
      IllegalArgumentException second =
          new IllegalArgumentException("Second failure");
      FinalizationFailureCollector collector =
          new FinalizationFailureCollector(processingError);

      collector.run(throwing(first));
      collector.run(throwing(second));
      collector.attachToProcessingError();

      assertEquals(1, processingError.getSuppressed().length);
      assertSame(first, processingError.getSuppressed()[0]);
      assertEquals(1, first.getSuppressed().length);
      assertSame(second, first.getSuppressed()[0]);
    }

    @Test
    @DisplayName("Should do nothing when no failure was captured")
    void shouldDoNothingWhenNoFailureWasCaptured() {
      AssertionError processingError =
          new AssertionError("Simulated processing error");
      FinalizationFailureCollector collector =
          new FinalizationFailureCollector(processingError);

      collector.attachToProcessingError();

      assertEquals(0, processingError.getSuppressed().length);
    }

    @Test
    @DisplayName("Should do nothing when there is no processing error")
    void shouldDoNothingWhenThereIsNoProcessingError() {
      IllegalStateException failure =
          new IllegalStateException("Simulated finalization failure");
      FinalizationFailureCollector collector =
          collectorWithoutProcessingError();

      collector.run(throwing(failure));

      assertDoesNotThrow(collector::attachToProcessingError);
      assertEquals(0, failure.getSuppressed().length);
    }

    @Test
    @DisplayName("Should ignore the processing error when a step throws it again")
    void shouldIgnoreProcessingErrorThrownByStep() {
      AssertionError processingError =
          new AssertionError("Simulated processing error");
      FinalizationFailureCollector collector =
          new FinalizationFailureCollector(processingError);

      collector.run(throwing(processingError));
      collector.attachToProcessingError();

      assertEquals(0, processingError.getSuppressed().length);
      assertDoesNotThrow(collector::rethrowIfFailed);
    }

    @Test
    @DisplayName("Should prevent circular suppression with the processing error")
    void shouldPreventCircularSuppression() {
      AssertionError processingError =
          new AssertionError("Simulated processing error");
      IllegalStateException failure =
          new IllegalStateException("Simulated finalization failure");
      FinalizationFailureCollector collector =
          new FinalizationFailureCollector(processingError);

      collector.run(throwing(failure));
      collector.run(throwing(processingError));
      collector.attachToProcessingError();

      assertEquals(1, processingError.getSuppressed().length);
      assertSame(failure, processingError.getSuppressed()[0]);
      assertEquals(0, failure.getSuppressed().length);
    }
  }

  private static FinalizationFailureCollector collectorWithoutProcessingError() {
    return new FinalizationFailureCollector(null);
  }

  private static Runnable recording(List<String> executed, String label) {
    return () -> executed.add(label);
  }

  private static Runnable throwing(RuntimeException failure) {
    return () -> {
      throw failure;
    };
  }

  private static Runnable throwing(Error failure) {
    return () -> {
      throw failure;
    };
  }
}
