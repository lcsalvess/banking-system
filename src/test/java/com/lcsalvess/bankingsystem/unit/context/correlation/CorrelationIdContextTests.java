package com.lcsalvess.bankingsystem.unit.context.correlation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.lcsalvess.bankingsystem.context.correlation.CorrelationIdContext;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

class CorrelationIdContextTests {

  private static final String MDC_KEY = "correlationId";

  @BeforeEach
  void setUp() {
    CorrelationIdContext.clear();
  }

  @AfterEach
  void tearDown() {
    CorrelationIdContext.clear();
  }

  @Test
  @DisplayName("Should return null when the correlation context is empty")
  void shouldReturnNullWhenContextIsEmpty() {
    assertNull(CorrelationIdContext.current());
  }

  @Test
  @DisplayName("Should return the UUID when the correlation ID is valid")
  void shouldReturnUuidWhenCorrelationIdIsValid() {
    UUID expected = UUID.randomUUID();

    CorrelationIdContext.set(expected);

    assertEquals(expected, CorrelationIdContext.current());
  }

  @Test
  @DisplayName("Should return null when the correlation ID is invalid")
  void shouldReturnNullWhenCorrelationIdIsInvalid() {
    MDC.put(MDC_KEY, "invalid-uuid");

    assertNull(CorrelationIdContext.current());
  }

  @Test
  @DisplayName("Should store the correlation ID in the current context")
  void shouldStoreCorrelationIdInCurrentContext() {
    UUID expected = UUID.randomUUID();

    CorrelationIdContext.set(expected);

    assertEquals(expected.toString(), MDC.get(MDC_KEY));
    assertEquals(expected, CorrelationIdContext.current());
  }

  @Test
  @DisplayName("Should reject a null correlation ID")
  void shouldRejectNullCorrelationId() {
    assertThrows(
        NullPointerException.class,
        () -> CorrelationIdContext.set(null)
    );

    assertNull(MDC.get(MDC_KEY));
  }

  @Test
  @DisplayName("Should remove the correlation ID from the current context")
  void shouldRemoveCorrelationIdFromCurrentContext() {
    CorrelationIdContext.set(UUID.randomUUID());

    CorrelationIdContext.clear();

    assertNull(MDC.get(MDC_KEY));
    assertNull(CorrelationIdContext.current());
  }

  @Test
  @DisplayName("Should clear the context when no previous correlation ID exists")
  void shouldClearContextWhenNoPreviousCorrelationIdExists() {
    UUID expected = UUID.randomUUID();

    try (CorrelationIdContext.Scope ignored =
             CorrelationIdContext.open(expected)) {
      assertEquals(expected, CorrelationIdContext.current());
    }

    assertNull(CorrelationIdContext.current());
  }

  @Test
  @DisplayName("Should restore the previous correlation ID when one exists")
  void shouldRestorePreviousCorrelationIdWhenOneExists() {
    UUID previous = UUID.randomUUID();
    UUID current = UUID.randomUUID();

    CorrelationIdContext.set(previous);

    try (CorrelationIdContext.Scope ignored =
             CorrelationIdContext.open(current)) {
      assertEquals(current, CorrelationIdContext.current());
    }

    assertEquals(previous, CorrelationIdContext.current());
  }

  @Test
  @DisplayName("Should restore the previous context after an exception")
  void shouldRestorePreviousContextAfterException() {
    UUID previous = UUID.randomUUID();
    UUID current = UUID.randomUUID();

    CorrelationIdContext.set(previous);

    assertThrows(
        IllegalStateException.class,
        () -> {
          try (CorrelationIdContext.Scope ignored =
                   CorrelationIdContext.open(current)) {
            assertEquals(current, CorrelationIdContext.current());

            throw new IllegalStateException("Simulated processing failure");
          }
        }
    );

    assertEquals(previous, CorrelationIdContext.current());
  }
}
