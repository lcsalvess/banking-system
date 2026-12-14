package com.lcsalvess.dovaryn.service.security.ratelimit;

import com.lcsalvess.dovaryn.exception.security.RateLimitExceededException;
import com.lcsalvess.dovaryn.exception.security.RateLimitOperation;
import com.lcsalvess.dovaryn.exception.security.RateLimitScope;
import com.lcsalvess.dovaryn.properties.security.LoginRateLimitProperties;
import com.lcsalvess.dovaryn.util.normalization.UsernameNormalizer;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;

/**
 * Applies rate limits to sensitive API operations.
 *
 * <p>Login attempts are limited independently by client IP, username and IP,
 * and username alone. Password change attempts are limited per authenticated
 * user.
 *
 * <p>IP limits are handled by {@link IpRateLimiter} (Bucket4j). Attempt
 * counters are handled by {@link AttemptCounterStore} (Caffeine) and are
 * updated atomically before password verification. Successful operations can
 * reset their associated counters, while infrastructure failures can cancel
 * attempts that could not be evaluated.
 *
 * <p>The state is held in memory, is not shared between application instances,
 * and may be lost on restart or when entries are evicted from the cache.
 */
@Service
public class RateLimitProtectionService {

  private static final String USERNAME_AND_IP_PREFIX = "username-ip:";
  private static final String USERNAME_PREFIX = "username:";
  private static final String PASSWORD_CHANGE_PREFIX = "password-change:";

  private final LoginRateLimitProperties properties;
  private final Clock clock;
  private final IpRateLimiter ipRateLimiter;
  private final AttemptCounterStore attemptCounters;

  public RateLimitProtectionService(
      LoginRateLimitProperties properties,
      Clock clock,
      MeterRegistry meterRegistry
  ) {
    RateLimitRejector rejector = new RateLimitRejector(meterRegistry);

    this.properties = properties;
    this.clock = clock;
    this.ipRateLimiter = new IpRateLimiter(properties, clock, rejector);
    this.attemptCounters = new AttemptCounterStore(properties, rejector);
  }

  /**
   * Admits a login attempt or throws {@link RateLimitExceededException}.
   *
   * <p>Consumes an IP token and records the attempt for both the
   * username/IP combination and the username. The caller should invoke
   * {@link #recordSuccessfulLogin(LoginAttempt)} when the credentials
   * are valid, or {@link #cancelAttempt(LoginAttempt)} if verification
   * cannot be completed because of an infrastructure failure.
   */
  public LoginAttempt beginAttempt(String clientIp, String username) {
    String ip = ipRateLimiter.consume(clientIp);

    String normalizedUsername = normalizeUsername(username);
    String usernameAndIpKey = usernameAndIpKey(normalizedUsername, ip);
    String usernameKey = usernameKey(normalizedUsername);
    Instant now = clock.instant();

    Instant usernameAndIpWindowStartedAt = attemptCounters.reserve(
        usernameAndIpKey,
        properties.maxFailedAttempts(),
        RateLimitOperation.LOGIN,
        RateLimitScope.USERNAME_AND_IP,
        now
    );

    Instant usernameWindowStartedAt;

    try {
      usernameWindowStartedAt = attemptCounters.reserve(
          usernameKey,
          properties.maxFailedAttemptsPerUsername(),
          RateLimitOperation.LOGIN,
          RateLimitScope.USERNAME,
          now
      );
    } catch (RateLimitExceededException exception) {
      // The attempt was not admitted: it must not count against
      // the username/IP combination.
      attemptCounters.release(
          usernameAndIpKey,
          usernameAndIpWindowStartedAt
      );
      throw exception;
    }

    return new LoginAttempt(
        usernameAndIpKey,
        usernameAndIpWindowStartedAt,
        usernameKey,
        usernameWindowStartedAt
    );
  }

  /**
   * Resets the username and username/IP counters after a successful login.
   */
  public void recordSuccessfulLogin(LoginAttempt attempt) {
    attemptCounters.reset(attempt.usernameAndIpKey());
    attemptCounters.reset(attempt.usernameKey());
  }

  /**
   * Cancels an attempt that could not be evaluated, such as an
   * infrastructure failure. Does not alter a newer attempt sequence.
   */
  public void cancelAttempt(LoginAttempt attempt) {
    attemptCounters.release(
        attempt.usernameAndIpKey(),
        attempt.usernameAndIpWindowStartedAt()
    );

    attemptCounters.release(
        attempt.usernameKey(),
        attempt.usernameWindowStartedAt()
    );
  }

  /**
   * Admits a password change attempt for an authenticated user or throws
   * {@link RateLimitExceededException}.
   *
   * <p>Uses a separate key for each user, independently of login counters.
   * The caller should invoke
   * {@link #recordSuccessfulCurrentPasswordVerification(PasswordChangeAttempt)}
   * when the current password is confirmed, or
   * {@link #cancelPasswordChangeAttempt(PasswordChangeAttempt)} if
   * verification cannot be completed because of an infrastructure failure.
   */
  public PasswordChangeAttempt beginPasswordChangeAttempt(long userId) {
    String key = PASSWORD_CHANGE_PREFIX + userId;

    Instant windowStartedAt = attemptCounters.reserve(
        key,
        properties.maxFailedAttempts(),
        RateLimitOperation.PASSWORD_CHANGE,
        RateLimitScope.USER_ID,
        clock.instant()
    );

    return new PasswordChangeAttempt(key, windowStartedAt);
  }

  /**
   * Resets the password change counter after the current password
   * has been successfully verified.
   */
  public void recordSuccessfulCurrentPasswordVerification(
      PasswordChangeAttempt attempt
  ) {
    attemptCounters.reset(attempt.key());
  }

  /**
   * Cancels a password change attempt that could not be evaluated.
   * Does not alter a newer attempt sequence.
   */
  public void cancelPasswordChangeAttempt(PasswordChangeAttempt attempt) {
    attemptCounters.release(attempt.key(), attempt.windowStartedAt());
  }

  /**
   * Removes counters and blocks for a username across all IP addresses.
   *
   * <p>This method traverses in-memory keys and is intended for occasional
   * operations, such as administrative unlocking or tests, rather than
   * the normal login flow.
   */
  public void clearFailures(String username) {
    String normalizedUsername = normalizeUsername(username);

    attemptCounters.reset(usernameKey(normalizedUsername));
    attemptCounters.removeByPrefix(
        usernameAndIpKey(normalizedUsername, "")
    );
  }

  private static String normalizeUsername(String username) {
    String normalized = UsernameNormalizer.normalize(username);

    return normalized == null ? "" : normalized;
  }

  private static String usernameAndIpKey(
      String normalizedUsername,
      String ip
  ) {
    return USERNAME_AND_IP_PREFIX + normalizedUsername + "|" + ip;
  }

  private static String usernameKey(String normalizedUsername) {
    return USERNAME_PREFIX + normalizedUsername;
  }
}
