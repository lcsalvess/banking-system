package com.lcsalvess.dovaryn.event.transaction;

import com.lcsalvess.dovaryn.entity.transaction.TransactionType;
import java.util.UUID;

/**
 * Represents an event describing a completed account transaction.
 *
 * <p>Contains the transaction identifiers required for audit processing
 * and post-commit logging.
 *
 * @param type            the type of transaction performed
 * @param transactionCode the unique identifier of the transaction
 * @param actorId         identifier of the actor who performed the operation
 */
public record TransactionOperationEvent(
    TransactionType type,
    UUID transactionCode,
    String actorId
) {
}
