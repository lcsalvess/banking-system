package com.lcsalvess.dovaryn.event.client;

/**
 * Represents a client operation event published after a client-related transaction.
 *
 * @param type     the type of operation performed on the client
 * @param clientId the identifier of the affected client
 * @param actorId  identifier of the actor responsible for the operation
 */
public record ClientOperationEvent(
    ClientOperationType type,
    Long clientId,
    String actorId
) {
}
