package com.lcsalvess.dovaryn.event.user;

/**
 * Represents an event describing an operation performed on a user account.
 *
 * @param type    the type of user operation performed
 * @param userId  the identifier of the affected user
 * @param actorId identifier of the actor who performed the operation
 */
public record UserOperationEvent(
    UserOperationType type,
    Long userId,
    String actorId
) {
}
