package com.lcsalvess.dovaryn.event.user;

import com.lcsalvess.dovaryn.entity.user.Role;

/**
 * Represents an event describing a user's role change.
 *
 * @param userId       the identifier of the affected user
 * @param actorId      the internal user ID of the actor who performed the change
 * @param previousRole the role assigned before the change
 * @param newRole      the role assigned after the change
 */
public record UserRoleChangedEvent(
    Long userId,
    String actorId,
    Role previousRole,
    Role newRole
) {
}
