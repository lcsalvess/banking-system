package com.lcsalvess.dovaryn.service.security.authentication;

import com.lcsalvess.dovaryn.entity.user.User;
import com.lcsalvess.dovaryn.exception.messages.ApiErrorMessages;
import com.lcsalvess.dovaryn.exception.user.UserNotFoundException;
import com.lcsalvess.dovaryn.repository.UserRepository;
import com.lcsalvess.dovaryn.service.security.CurrentUserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handles authenticated user logout operations.
 */
@Service
public class LogoutService {

  private final UserRepository userRepository;
  private final CurrentUserService currentUserService;

  public LogoutService(
      UserRepository userRepository,
      CurrentUserService currentUserService
  ) {
    this.userRepository = userRepository;
    this.currentUserService = currentUserService;
  }

  /**
   * Logs out the authenticated user by invalidating all previously issued JWTs.
   *
   * <p>Uses pessimistic locking to serialize concurrent security-sensitive
   * modifications to the user account.
   *
   * @throws UserNotFoundException if the authenticated user no longer exists
   */
  @Transactional
  public void logout() {
    Long userId = currentUserService.getCurrentUser().getId();

    User user = userRepository.findByIdForUpdate(userId)
        .orElseThrow(() -> new UserNotFoundException(
            ApiErrorMessages.USER_NOT_FOUND
        ));

    user.invalidateTokens();
  }
}
