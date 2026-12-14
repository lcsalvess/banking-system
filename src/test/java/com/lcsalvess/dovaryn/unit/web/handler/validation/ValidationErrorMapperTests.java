package com.lcsalvess.dovaryn.unit.web.handler.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lcsalvess.dovaryn.web.handler.validation.ValidationErrorMapper;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("Validation error mapper")
class ValidationErrorMapperTests {

  private static final String FIELD = "name";

  @Nested
  @DisplayName("Required validations")
  class RequiredValidationTests {

    @ParameterizedTest
    @ValueSource(strings = {
        "NotBlank",
        "NotNull",
        "NotEmpty"
    })
    void shouldPrioritizeRequiredValidationOverPreviousErrors(
        String code
    ) {

      Map<String, String> errors = new LinkedHashMap<>();
      errors.put(FIELD, "Previous validation error");

      Set<String> requiredFields = new HashSet<>();

      ValidationErrorMapper.addFieldError(
          errors,
          requiredFields,
          FIELD,
          code,
          "Required field error"
      );

      assertEquals("Required field error", errors.get(FIELD));
      assertTrue(requiredFields.contains(FIELD));
    }

    @Test
    void shouldIgnoreNonRequiredErrorsAfterRequiredValidation() {
      Map<String, String> errors = new LinkedHashMap<>();
      errors.put(FIELD, "Required field error");

      Set<String> requiredFields = new HashSet<>();
      requiredFields.add(FIELD);

      ValidationErrorMapper.addFieldError(
          errors,
          requiredFields,
          FIELD,
          "Pattern",
          "Pattern validation error"
      );

      assertEquals("Required field error", errors.get(FIELD));
      assertEquals(1, errors.size());
    }
  }

  @Nested
  @DisplayName("Non-required validations")
  class NonRequiredValidationTests {

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"Pattern"})
    void shouldAddErrorWhenValidationIsNotRequired(String code) {
      Map<String, String> errors = new LinkedHashMap<>();
      Set<String> requiredFields = new HashSet<>();

      ValidationErrorMapper.addFieldError(
          errors,
          requiredFields,
          FIELD,
          code,
          "Invalid field value"
      );

      assertEquals("Invalid field value", errors.get(FIELD));
      assertFalse(requiredFields.contains(FIELD));
    }

    @Test
    void shouldAccumulateMultipleErrorsForTheSameField() {
      Map<String, String> errors = new LinkedHashMap<>();
      Set<String> requiredFields = new HashSet<>();

      ValidationErrorMapper.addFieldError(
          errors,
          requiredFields,
          FIELD,
          "Pattern",
          "Pattern validation error"
      );

      ValidationErrorMapper.addFieldError(
          errors,
          requiredFields,
          FIELD,
          "Size",
          "Size validation error"
      );

      assertEquals(
          "Pattern validation error; Size validation error",
          errors.get(FIELD)
      );
    }
  }

  @Nested
  @DisplayName("Error accumulation")
  class ErrorAccumulationTests {

    @Test
    void shouldAppendMessagesWhenFieldAlreadyHasAnError() {
      Map<String, String> errors = new LinkedHashMap<>();

      ValidationErrorMapper.addError(
          errors,
          FIELD,
          "First error"
      );

      ValidationErrorMapper.addError(
          errors,
          FIELD,
          "Second error"
      );

      assertEquals(
          "First error; Second error",
          errors.get(FIELD)
      );
    }

    @Test
    void shouldKeepErrorsForDifferentFieldsIndependent() {
      Map<String, String> errors = new LinkedHashMap<>();

      ValidationErrorMapper.addError(
          errors,
          "name",
          "Invalid name"
      );

      ValidationErrorMapper.addError(
          errors,
          "email",
          "Invalid email"
      );

      assertEquals(2, errors.size());
      assertEquals("Invalid name", errors.get("name"));
      assertEquals("Invalid email", errors.get("email"));
    }
  }
}
