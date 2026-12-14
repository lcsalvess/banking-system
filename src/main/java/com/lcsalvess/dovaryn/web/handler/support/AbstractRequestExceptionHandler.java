package com.lcsalvess.dovaryn.web.handler.support;

import com.lcsalvess.dovaryn.dto.response.exception.ApiErrorResponse;
import com.lcsalvess.dovaryn.exception.messages.ApiErrorMessages;
import com.lcsalvess.dovaryn.web.handler.validation.ValidationExceptionHandler;
import java.time.Clock;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Provides shared HTTP request exception handling for the global exception handler.
 *
 * <p>Centralizes Spring MVC exception handling and standardized error response
 * construction while delegating validation response creation to a specialized
 * component.
 */
public abstract class AbstractRequestExceptionHandler
    extends ResponseEntityExceptionHandler {

  private final Clock clock;
  private final ValidationExceptionHandler validationExceptionHandler;

  protected AbstractRequestExceptionHandler(
      Clock clock,
      ValidationExceptionHandler validationExceptionHandler
  ) {
    this.clock = clock;
    this.validationExceptionHandler = validationExceptionHandler;
  }

  @Override
  protected @Nullable ResponseEntity<Object> handleHttpMessageNotReadable(
      @NonNull HttpMessageNotReadableException ex,
      @NonNull HttpHeaders headers,
      @NonNull HttpStatusCode status,
      @NonNull WebRequest request) {

    return buildErrorResponse(
        ex,
        headers,
        status,
        request,
        ApiErrorMessages.INVALID_REQUEST_DATA
    );
  }

  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      @NonNull MethodArgumentNotValidException ex,
      @NonNull HttpHeaders headers,
      @NonNull HttpStatusCode status,
      @NonNull WebRequest request
  ) {
    ApiErrorResponse body =
        validationExceptionHandler.handleMethodArgumentNotValid(ex, status);

    return handleExceptionInternal(
        ex,
        body,
        headers,
        status,
        request
    );
  }

  @Override
  protected @Nullable ResponseEntity<Object> handleMissingServletRequestParameter(
      @NonNull MissingServletRequestParameterException ex,
      @NonNull HttpHeaders headers,
      @NonNull HttpStatusCode status,
      @NonNull WebRequest request) {

    return buildErrorResponse(
        ex,
        headers,
        status,
        request,
        ApiErrorMessages.MISSING_REQUIRED_PARAMETER
    );
  }

  /**
   * Handles missing required headers and other servlet request binding failures.
   *
   * <p>Ensures that missing headers, such as Idempotency-Key, receive
   * the standardized API error response instead of Spring's default
   * ProblemDetail response.
   *
   * @param ex      the servlet request binding exception
   * @param headers the response headers
   * @param status  the HTTP response status
   * @param request the current web request
   * @return the standardized error response, or null if no response is produced
   */
  @Override
  protected @Nullable ResponseEntity<Object> handleServletRequestBindingException(
      @NonNull ServletRequestBindingException ex,
      @NonNull HttpHeaders headers,
      @NonNull HttpStatusCode status,
      @NonNull WebRequest request) {

    String message = ex instanceof MissingRequestHeaderException
        ? ApiErrorMessages.MISSING_REQUIRED_PARAMETER
        : ApiErrorMessages.INVALID_REQUEST_PARAMETER;

    return buildErrorResponse(
        ex,
        headers,
        status,
        request,
        message
    );
  }

  @Override
  protected @Nullable ResponseEntity<Object> handleTypeMismatch(
      @NonNull TypeMismatchException ex,
      @NonNull HttpHeaders headers,
      @NonNull HttpStatusCode status,
      @NonNull WebRequest request) {

    return buildErrorResponse(
        ex,
        headers,
        status,
        request,
        ApiErrorMessages.INVALID_REQUEST_PARAMETER
    );
  }

  @Override
  protected @Nullable ResponseEntity<Object> handleNoResourceFoundException(
      @NonNull NoResourceFoundException ex,
      @NonNull HttpHeaders headers,
      @NonNull HttpStatusCode status,
      @NonNull WebRequest request) {

    return buildErrorResponse(
        ex,
        headers,
        status,
        request,
        ApiErrorMessages.RESOURCE_NOT_FOUND
    );
  }

  @Override
  protected @Nullable ResponseEntity<Object> handleHttpRequestMethodNotSupported(
      @NonNull HttpRequestMethodNotSupportedException ex,
      @NonNull HttpHeaders headers,
      @NonNull HttpStatusCode status,
      @NonNull WebRequest request) {

    ApiErrorResponse error = ApiErrorResponse.of(
        clock,
        status.value(),
        ApiErrorMessages.METHOD_NOT_ALLOWED
    );

    return handleExceptionInternal(
        ex,
        error,
        headers,
        status,
        request
    );
  }

  @Override
  protected @Nullable ResponseEntity<Object> handleHttpMediaTypeNotSupported(
      @NonNull HttpMediaTypeNotSupportedException ex,
      @NonNull HttpHeaders headers,
      @NonNull HttpStatusCode status,
      @NonNull WebRequest request) {

    return buildErrorResponse(
        ex,
        headers,
        status,
        request,
        ApiErrorMessages.UNSUPPORTED_MEDIA_TYPE
    );
  }

  private @Nullable ResponseEntity<Object> buildErrorResponse(
      Exception ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request,
      String message) {

    ApiErrorResponse error = ApiErrorResponse.of(
        clock,
        status.value(),
        message
    );

    return handleExceptionInternal(
        ex,
        error,
        headers,
        status,
        request
    );
  }
}
