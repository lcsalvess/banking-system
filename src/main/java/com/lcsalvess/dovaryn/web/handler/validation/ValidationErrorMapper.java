package com.lcsalvess.dovaryn.web.handler.validation;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Maps validation failures to standardized field error messages.
 *
 * <p>Required-field violations take precedence over other validation
 * violations for the same field.
 */
@Component
public class ValidationErrorMapper {

  private static final Set<String> REQUIRED_VALIDATIONS = Set.of(
      "NotBlank",
      "NotNull",
      "NotEmpty"
  );

  /**
   * Adds a validation error while preserving previously collected messages.
   *
   * @param errors  the field error map
   * @param field   the field associated with the error
   * @param message the validation message
   */
  public void addError(
      Map<String, String> errors,
      String field,
      String message
  ) {
    errors.merge(
        field,
        message,
        (existing, next) -> existing + "; " + next
    );
  }

  /**
   * Determines whether a validation constraint represents a required value.
   *
   * @param code the validation constraint code
   * @return true when the constraint represents a required value
   */
  public boolean isRequiredValidation(String code) {
    return REQUIRED_VALIDATIONS.contains(code);
  }

  /**
   * Creates an empty ordered map for collecting validation errors.
   *
   * @return an empty ordered validation error map
   */
  public Map<String, String> newErrorMap() {
    return new LinkedHashMap<>();
  }

  /**
   * Creates an empty set for tracking fields with required violations.
   *
   * @return an empty set of required fields
   */
  public Set<String> newRequiredFieldsSet() {
    return new HashSet<>();
  }
}
