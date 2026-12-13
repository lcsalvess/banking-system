package com.lcsalvess.dovaryn.web.audit.request;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Resolves the endpoint path stored in the audit trail.
 *
 * <p>The result has bounded cardinality and never contains client-chosen
 * text or identifiers, so it is safe for the append-only audit table.
 */
public final class AuditEndpointPathSanitizer {

  private static final String API_BASE_PATH = "/api/v1";

  /*
   * Routes known to the API. Used only when a request was rejected before
   * MVC dispatch (no route pattern available), so that client-controlled
   * path text never reaches the append-only audit table. Keep in sync with
   * SecurityConfig; an unlisted literal degrades safely to {id}.
   */
  private static final Set<String> KNOWN_RESOURCES = Set.of(
      "auth", "users", "clients", "accounts", "transactions",
      "audit-events"
  );

  private static final Set<String> KNOWN_ACTIONS = Set.of(
      "login", "logout", "password",
      "deposits", "withdrawals", "transfers",
      "accounts", "transactions",
      "deactivate", "reactivate", "role",
      "me"
  );

  private static final int MAX_UNMATCHED_SEGMENTS = 4;

  private AuditEndpointPathSanitizer() {
  }

  /**
   * Uses the MVC route pattern when available. For requests rejected
   * before MVC dispatch, falls back to the request URI reduced to known
   * route segments (see {@link #sanitizeUnmatchedPath}).
   */
  public static String pathOf(HttpServletRequest request) {
    Object matchingPattern = request.getAttribute(
        HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE
    );

    if (matchingPattern != null) {
      return matchingPattern.toString();
    }

    String path = request.getRequestURI();
    String contextPath = request.getContextPath();

    if (contextPath != null
        && !contextPath.isEmpty()
        && path.startsWith(contextPath)) {
      path = path.substring(contextPath.length());
    }

    return sanitizeUnmatchedPath(path);
  }

  /**
   * Checks whether a path is outside the versioned API.
   *
   * @param path the request path to inspect
   * @return {@code true} when the path is outside the API
   */
  public static boolean isOutsideApi(String path) {
    return !path.equals(API_BASE_PATH)
        && !path.startsWith(API_BASE_PATH + "/");
  }

  /**
   * Keeps only the API base path, a known resource, and known action
   * literals. Every other segment becomes {id}; an unknown resource
   * collapses the whole path to {unmatched}. The result has bounded
   * cardinality and never contains client-chosen text or identifiers.
   */
  private static String sanitizeUnmatchedPath(String path) {
    if (isOutsideApi(path)) {
      return path;
    }

    StringBuilder sanitized = new StringBuilder(API_BASE_PATH);
    int kept = 0;

    for (String segment : path.substring(API_BASE_PATH.length()).split("/", -1)) {
      if (segment.isEmpty()) {
        continue;
      }

      if (kept == MAX_UNMATCHED_SEGMENTS) {
        break;
      }

      if (kept == 0) {
        if (!KNOWN_RESOURCES.contains(segment)) {
          return API_BASE_PATH + "/{unmatched}";
        }

        sanitized.append('/').append(segment);
      } else {
        sanitized.append('/').append(
            KNOWN_ACTIONS.contains(segment) ? segment : "{id}"
        );
      }

      kept++;
    }

    return sanitized.toString();
  }
}
