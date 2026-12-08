package com.lcsalvess.dovaryn.event.transaction;

import com.lcsalvess.dovaryn.entity.transaction.TransactionType;
import java.util.UUID;

/**
 * Represents an event describing a completed account transfer.
 *
 * <p>Contains the transfer identifiers required for audit processing
 * and post-commit logging.
 *
 * @param type         the type of transfer operation
 * @param transferCode the unique identifier shared by both transfer transactions
 * @param actorId      the internal user ID of the user who performed the transfer
 */
public record TransactionTransferEvent(
    TransactionType type,
    UUID transferCode,
    String actorId
) {
}
