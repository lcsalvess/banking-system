package com.lcsalvess.dovaryn.event.account;

/**
 * Represents an account lifecycle operation performed by a user.
 *
 * @param accountId identifier of the affected account
 * @param type      the type of account operation performed
 * @param actorId   internal user ID of the actor who performed the operation
 */
public record AccountOperationEvent(
    Long accountId,
    AccountOperationType type,
    String actorId
) {
}
