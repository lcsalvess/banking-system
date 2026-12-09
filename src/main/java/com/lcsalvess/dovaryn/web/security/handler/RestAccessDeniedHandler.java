package com.lcsalvess.dovaryn.web.security.handler;

import com.lcsalvess.dovaryn.dto.response.exception.ApiErrorResponse;
import com.lcsalvess.dovaryn.exception.messages.ApiErrorMessages;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Handles access-denied failures for REST endpoints and returns standardized
 * JSON responses.
 */
@Component
public class RestAccessDeniedHandler implements AccessDeniedHandler {

  private static final Logger log =
      LoggerFactory.getLogger(RestAccessDeniedHandler.class);

  private final JsonMapper jsonMapper;
  private final Clock clock;

  public RestAccessDeniedHandler(JsonMapper jsonMapper, Clock clock) {
    this.jsonMapper = jsonMapper;
    this.clock = clock;
  }

  @Override
  public void handle(
      HttpServletRequest request,
      HttpServletResponse response,
      AccessDeniedException exception
  ) throws IOException {

    log.warn(
        "Access denied: method={}, exceptionType={}",
        request.getMethod(),
        exception.getClass().getSimpleName()
    );

    final ApiErrorResponse errorResponse = ApiErrorResponse.of(
        clock,
        HttpServletResponse.SC_FORBIDDEN,
        ApiErrorMessages.ACCESS_DENIED_RESOURCE
    );

    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());

    response.getWriter().write(
        jsonMapper.writeValueAsString(errorResponse)
    );
  }
}
