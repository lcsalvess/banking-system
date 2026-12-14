package com.lcsalvess.dovaryn.web.handler.validation;

import java.util.Map;
import java.util.Set;

/**
 * Maps validation failures to standardized field error messages.
 *
 * <p>Required-field violations take precedence over other validation
 * violations for the same field.
 */
public final class ValidationErrorMapper {

  private static final Set<String> REQUIRED_VALIDATIONS = Set.of(
      "NotBlank",
      "NotNull",
      "NotEmpty"
  );

  private ValidationErrorMapper() {
  }

  /**
   * Adds a field error while preserving required-field precedence.
   *
   * @param errors         the field error map
   * @param requiredFields fields that already have required violations
   * @param field          the field associated with the error
   * @param code           the validation constraint code
   * @param message        the validation message
   */
  public static void addFieldError(
      Map<String, String> errors,
      Set<String> requiredFields,
      String field,
      String code,
      String message
  ) {

    if (isRequiredValidation(code)) {
      errors.put(field, message);
      requiredFields.add(field);
    } else if (!requiredFields.contains(field)) {
      addError(errors, field, message);
    }
  }

  /**
   * Adds an error while preserving previously collected messages.
   *
   * @param errors  the error map
   * @param field   the field associated with the error
   * @param message the validation message
   */
  public static void addError(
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

  private static boolean isRequiredValidation(String code) {
    return code != null && REQUIRED_VALIDATIONS.contains(code);
  }
}
