package com.lcsalvess.dovaryn.service.audit.recording.deduplication;

import com.lcsalvess.dovaryn.entity.user.User;
import com.lcsalvess.dovaryn.exception.security.RateLimitScope;
import com.lcsalvess.dovaryn.util.actor.ActorIds;

/**
 * Creates deduplication keys according to audit domain rules.
 *
 * <p>Keys identify repeated login blocks and HTTP failures. The deduplicator
 * itself does not need to know about users, actors or rate-limit scopes.
 */
public final class AuditEventDeduplicationKeyFactory {

  private AuditEventDeduplicationKeyFactory() {
  }

  /**
   * Creates a deduplication key for a rate-limited login block.
   *
   * <p>The key components depend on the configured rate-limit scope:
   * <ul>
   *   <li>{@code CLIENT_IP}: identifies the client IP address.</li>
   *   <li>{@code USERNAME}: identifies the username pseudonym.</li>
   *   <li>{@code USERNAME_AND_IP} and {@code USER_ID}: identify the
   *       combination of username pseudonym and client IP address.</li>
   * </ul>
   *
   * @param usernamePseudonym pseudonym representing the affected username
   * @param clientIp          IP address associated with the blocked request
   * @param scope             rate-limit scope used to determine the key components
   * @return deduplication key for the login block
   */
  public static String blockKey(
      String usernamePseudonym,
      String clientIp,
      RateLimitScope scope
  ) {
    return switch (scope) {
      case CLIENT_IP -> scope + "|" + clientIp;
      case USERNAME -> scope + "|" + usernamePseudonym;
      case USERNAME_AND_IP, USER_ID -> scope + "|" + usernamePseudonym + "|" + clientIp;
    };
  }

  /**
   * Creates a deduplication key for an HTTP failure.
   *
   * <p>The key combines the actor identity, client IP address, HTTP method,
   * request path, response status and failure reason.
   *
   * @param actor      authenticated user associated with the request, or
   *                   {@code null} when the request is anonymous
   * @param clientIp   IP address associated with the failed request
   * @param method     HTTP method used by the request
   * @param path       request path
   * @param httpStatus HTTP response status code
   * @param reason     reason associated with the failure
   * @return deduplication key for the HTTP failure
   */
  public static String httpFailureKey(
      User actor,
      String clientIp,
      String method,
      String path,
      int httpStatus,
      String reason
  ) {
    String subject = deduplicationSubject(actor);

    return String.join(
        "|",
        subject,
        String.valueOf(clientIp),
        method,
        path,
        String.valueOf(httpStatus),
        reason
    );
  }

  /**
   * Resolves the actor identifier used in a deduplication key.
   *
   * <p>Anonymous requests receive the {@code anonymous} identifier.
   * Actors with a valid positive ID use their canonical user actor ID.
   * Actors without a valid ID receive the {@code unknown} identifier.
   *
   * @param actor user associated with the audit event, or {@code null}
   * @return actor identifier suitable for deduplication
   */
  private static String deduplicationSubject(User actor) {
    if (actor == null) {
      return "anonymous";
    }

    Long id = actor.getId();

    // Best-effort path: an actor without a valid ID must not make
    // deduplication throw and mask the original request failure.
    return id != null && id > 0
        ? ActorIds.forUser(id)
        : "unknown";
  }
}
