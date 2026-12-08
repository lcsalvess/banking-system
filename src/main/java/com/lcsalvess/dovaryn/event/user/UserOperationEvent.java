package com.lcsalvess.dovaryn.event.user;

/**
 * Represents an event describing an operation performed on a user account.
 *
 * @param userId  the identifier of the affected user
 * @param actorId the internal user ID of the actor who performed the operation
 * @param type    the type of user operation performed
 */
public record UserOperationEvent(
    Long userId,
    String actorId,
    UserOperationType type
) {
}
