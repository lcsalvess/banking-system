package com.lcsalvess.dovaryn.event.account;

/**
 * Represents an account lifecycle operation performed by an actor.
 *
 * @param type      the type of account operation performed
 * @param accountId identifier of the affected account
 * @param actorId   identifier of the actor who performed the operation
 */
public record AccountOperationEvent(
    AccountOperationType type,
    Long accountId,
    String actorId
) {
}
