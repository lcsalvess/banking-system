package com.lcsalvess.dovaryn.dto.request.user;

import com.lcsalvess.dovaryn.entity.user.Role;
import com.lcsalvess.dovaryn.validation.messages.ValidationMessages;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record UserRoleUpdateRequestDto(
    @Schema(
        description = "New role for the user.",
        example = "EMPLOYEE"
    )
    @NotNull(message = ValidationMessages.REQUIRED_USER_ROLE)
    Role role
) {
}
