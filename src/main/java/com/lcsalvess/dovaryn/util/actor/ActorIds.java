package com.lcsalvess.dovaryn.util.actor;

/**
 * Creates unambiguous identifiers for user and system actors.
 */
public final class ActorIds {

  private static final String USER_PREFIX = "user:";

  private ActorIds() {
  }

  /**
   * Creates an actor identifier for a user.
   *
   * @param userId the internal identifier of the user
   * @return the prefixed user identifier
   * @throws IllegalArgumentException if the user ID is null or non-positive
   */
  public static String forUser(Long userId) {
    if (userId == null || userId <= 0) {
      throw new IllegalArgumentException("A positive user ID is required.");
    }

    return USER_PREFIX + userId;
  }

  /**
   * Returns the identifier for system-generated operations.
   *
   * @return the system actor identifier
   */
  public static String forSystem() {
    return SystemActor.NAME;
  }
}
