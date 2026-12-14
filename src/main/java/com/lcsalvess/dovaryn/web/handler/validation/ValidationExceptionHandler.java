package com.lcsalvess.dovaryn.web.handler.validation;

import com.lcsalvess.dovaryn.dto.response.exception.ApiErrorResponse;
import com.lcsalvess.dovaryn.exception.messages.ApiErrorMessages;
import jakarta.validation.ConstraintViolationException;
import java.time.Clock;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.MethodArgumentNotValidException;

/**
 * Handles validation failures and builds standardized API error responses.
 *
 * <p>Prioritizes required-field violations and preserves deterministic
 * validation messages for individual fields and global errors.
 */
@Component
public class ValidationExceptionHandler {

  private final Clock clock;
  private final ValidationErrorMapper validationErrorMapper;

  public ValidationExceptionHandler(
      Clock clock,
      ValidationErrorMapper validationErrorMapper
  ) {
    this.clock = clock;
    this.validationErrorMapper = validationErrorMapper;
  }

  /**
   * Handles Jakarta Bean Validation constraint violations.
   *
   * @param exception the constraint violation exception
   * @return the standardized bad-request response containing field errors
   */
  public ApiErrorResponse handleConstraintViolation(
      ConstraintViolationException exception) {

    Map<String, String> errors = validationErrorMapper.newErrorMap();
    Set<String> requiredFields =
        validationErrorMapper.newRequiredFieldsSet();

    exception.getConstraintViolations().forEach(violation -> {
      String propertyPath = violation.getPropertyPath().toString();

      String field = propertyPath.substring(
          propertyPath.lastIndexOf('.') + 1
      );

      String code = violation.getConstraintDescriptor()
          .getAnnotation()
          .annotationType()
          .getSimpleName();

      String message = violation.getMessage();

      if (validationErrorMapper.isRequiredValidation(code)) {
        errors.put(field, message);
        requiredFields.add(field);
      } else if (!requiredFields.contains(field)) {
        validationErrorMapper.addError(errors, field, message);
      }
    });

    return ApiErrorResponse.of(
        clock,
        HttpStatus.BAD_REQUEST.value(),
        ApiErrorMessages.VALIDATION_ERROR,
        errors
    );
  }

  /**
   * Builds the validation response for invalid request bodies.
   *
   * @param exception the method argument validation exception
   * @param status    the HTTP status determined by Spring MVC
   * @return the standardized validation error response
   */
  public ApiErrorResponse handleMethodArgumentNotValid(
      MethodArgumentNotValidException exception,
      HttpStatusCode status
  ) {
    Map<String, String> errors = validationErrorMapper.newErrorMap();
    Set<String> requiredFields =
        validationErrorMapper.newRequiredFieldsSet();

    exception.getBindingResult().getFieldErrors().forEach(error -> {
      String field = error.getField();
      String message = error.getDefaultMessage() != null
          ? error.getDefaultMessage()
          : "Valor inválido";

      if (validationErrorMapper.isRequiredValidation(error.getCode())) {
        errors.put(field, message);
        requiredFields.add(field);
      } else if (!requiredFields.contains(field)) {
        validationErrorMapper.addError(errors, field, message);
      }
    });

    for (var error : exception.getBindingResult().getGlobalErrors()) {
      String message = error.getDefaultMessage();

      if (message == null) {
        message = "Objeto inválido";
      }

      validationErrorMapper.addError(
          errors,
          error.getObjectName(),
          message
      );
    }

    return ApiErrorResponse.of(
        clock,
        status.value(),
        ApiErrorMessages.VALIDATION_ERROR,
        errors
    );
  }
}
