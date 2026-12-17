package com.lcsalvess.dovaryn.unit.bootstrap;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.lcsalvess.dovaryn.bootstrap.AdminBootstrapService;
import com.lcsalvess.dovaryn.entity.audit.AuditEntityType;
import com.lcsalvess.dovaryn.entity.audit.AuditEventType;
import com.lcsalvess.dovaryn.entity.user.User;
import com.lcsalvess.dovaryn.repository.UserRepository;
import com.lcsalvess.dovaryn.service.audit.AuditService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AdminBootstrapServiceTests {

  private static final Long ADMINISTRATOR_ID = 42L;

  @Mock
  private UserRepository userRepository;

  @Mock
  private AuditService auditService;

  @Mock
  private User administrator;

  private AdminBootstrapService service;

  @BeforeEach
  void setUp() {
    service = new AdminBootstrapService(userRepository, auditService);
  }

  @Test
  @DisplayName("Should persist the administrator and record a system audit event")
  void shouldPersistAdministratorAndRecordAuditEvent() {
    when(userRepository.saveAndFlush(administrator)).thenReturn(administrator);
    when(administrator.getId()).thenReturn(ADMINISTRATOR_ID);

    User result = service.create(administrator);

    assertSame(administrator, result);
    verify(userRepository).saveAndFlush(administrator);
    verify(administrator).getId();
    verify(auditService).recordSystemSuccess(
        AuditEventType.USER_CREATED,
        AuditEntityType.USER,
        ADMINISTRATOR_ID.toString()
    );
    verifyNoMoreInteractions(userRepository, auditService, administrator);
  }

  @Test
  @DisplayName("Should propagate audit persistence failures")
  void shouldPropagateAuditPersistenceFailure() {
    when(userRepository.saveAndFlush(administrator)).thenReturn(administrator);
    when(administrator.getId()).thenReturn(ADMINISTRATOR_ID);
    doThrow(new IllegalStateException("Audit persistence failed."))
        .when(auditService)
        .recordSystemSuccess(
            AuditEventType.USER_CREATED,
            AuditEntityType.USER,
            ADMINISTRATOR_ID.toString()
        );

    assertThrows(IllegalStateException.class, () -> service.create(administrator));

    verify(userRepository).saveAndFlush(administrator);
    verify(administrator).getId();
    verify(auditService).recordSystemSuccess(
        AuditEventType.USER_CREATED,
        AuditEntityType.USER,
        ADMINISTRATOR_ID.toString()
    );
    verifyNoMoreInteractions(userRepository, auditService, administrator);
  }

  @Test
  @DisplayName("Should reject a null administrator")
  void shouldRejectNullAdministrator() {
    assertThrows(NullPointerException.class, () -> service.create(null));

    verifyNoMoreInteractions(userRepository, auditService);
  }
}
