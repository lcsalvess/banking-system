package com.lcsalvess.dovaryn.bootstrap;

import com.lcsalvess.dovaryn.entity.audit.AuditEntityType;
import com.lcsalvess.dovaryn.entity.audit.AuditEventType;
import com.lcsalvess.dovaryn.entity.user.User;
import com.lcsalvess.dovaryn.repository.UserRepository;
import com.lcsalvess.dovaryn.service.audit.AuditService;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the initial administrator and records the corresponding audit event.
 *
 * <p>The administrator and its audit event are persisted in the same transaction.
 */
@Service
public class AdminBootstrapService {

  private final UserRepository userRepository;
  private final AuditService auditService;

  public AdminBootstrapService(
      UserRepository userRepository,
      AuditService auditService
  ) {
    this.userRepository = userRepository;
    this.auditService = auditService;
  }

  /**
   * Persists the initial administrator and records its creation as a system operation.
   *
   * @param administrator the initial administrator to create
   * @return the persisted administrator
   */
  @Transactional
  public User create(User administrator) {
    User requiredAdministrator = Objects.requireNonNull(
        administrator,
        "The initial administrator is required."
    );

    User savedAdministrator =
        userRepository.saveAndFlush(requiredAdministrator);

    String administratorId = Objects.requireNonNull(
        savedAdministrator.getId(),
        "The persisted administrator ID is required."
    ).toString();

    auditService.recordSystemSuccess(
        AuditEventType.USER_CREATED,
        AuditEntityType.USER,
        administratorId
    );

    return savedAdministrator;
  }
}
