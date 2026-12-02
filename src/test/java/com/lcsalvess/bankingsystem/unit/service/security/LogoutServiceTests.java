package com.lcsalvess.bankingsystem.unit.service.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lcsalvess.bankingsystem.entity.user.User;
import com.lcsalvess.bankingsystem.exception.messages.ApiErrorMessages;
import com.lcsalvess.bankingsystem.exception.user.UserNotFoundException;
import com.lcsalvess.bankingsystem.repository.UserRepository;
import com.lcsalvess.bankingsystem.service.security.CurrentUserService;
import com.lcsalvess.bankingsystem.service.security.LogoutService;
import com.lcsalvess.bankingsystem.testsupport.UserTestFactory;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class LogoutServiceTests {

  private static final Long USER_ID = 1L;

  @Mock
  private UserRepository userRepository;

  @Mock
  private CurrentUserService currentUserService;

  private LogoutService logoutService;
  private User principal;
  private User persistedUser;

  @BeforeEach
  void setUp() {
    logoutService = new LogoutService(
        userRepository,
        currentUserService
    );

    principal = UserTestFactory.userBuilder()
        .withId(USER_ID)
        .build();

    persistedUser = UserTestFactory.userBuilder()
        .withId(USER_ID)
        .build();
  }

  @Test
  @DisplayName("Should invalidate all previously issued tokens")
  void shouldInvalidatePreviouslyTokens() {
    when(currentUserService.getCurrentUser())
        .thenReturn(principal);
    when(userRepository.findByIdForUpdate(USER_ID))
        .thenReturn(Optional.of(persistedUser));

    int previousVersion = persistedUser.getTokenVersion();

    logoutService.logout();

    assertEquals(
        previousVersion + 1,
        persistedUser.getTokenVersion()
    );

    verify(currentUserService).getCurrentUser();
    verify(userRepository).findByIdForUpdate(USER_ID);
  }

  @Test
  @DisplayName("Should throw when the authenticated user no longer exists")
  void shouldThrowWhenUserDoesNotExist() {
    when(currentUserService.getCurrentUser()).thenReturn(principal);
    when(userRepository.findByIdForUpdate(USER_ID))
        .thenReturn(Optional.empty());

    UserNotFoundException exception = assertThrows(
        UserNotFoundException.class,
        () -> logoutService.logout()
    );

    assertEquals(
        ApiErrorMessages.USER_NOT_FOUND,
        exception.getMessage()
    );

    verify(currentUserService).getCurrentUser();
    verify(userRepository).findByIdForUpdate(USER_ID);
  }
}
