package com.lcsalvess.dovaryn.service.security.ratelimit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.lcsalvess.dovaryn.exception.security.RateLimitOperation;
import com.lcsalvess.dovaryn.exception.security.RateLimitScope;
import com.lcsalvess.dovaryn.properties.security.LoginRateLimitProperties;
import java.io.Serial;
import java.time.Duration;
import java.time.Instant;

/**
 * In-memory attempt counters with failure windows and temporary blocks.
 */
final class AttemptCounterStore {

  private final LoginRateLimitProperties properties;
  private final RateLimitRejector rejector;
  private final Cache<String, AttemptState> states;

  AttemptCounterStore(
      LoginRateLimitProperties properties,
      RateLimitRejector rejector
  ) {
    this.properties = properties;
    this.rejector = rejector;

    this.states = Caffeine.newBuilder()
        .maximumSize(properties.maximumTrackedKeys())
        .expireAfterWrite(
            properties.failureWindow()
                .plus(properties.lockDuration())
        )
        .build();
  }

  /**
   * Atomically records an attempt for the key and returns the beginning of
   * the window in which it was recorded.
   *
   * <p>Throws if the key is already blocked. The attempt that reaches the
   * limit is still evaluated; subsequent attempts are rejected.
   */
  Instant reserve(
      String key,
      int limit,
      RateLimitOperation operation,
      RateLimitScope scope,
      Instant now
  ) {

    try {
      AttemptState updated = states.asMap().compute(key, (ignored, previous) -> {
        AttemptState current = activeState(previous, now);

        // Reject an active block without changing or extending it.
        if (current != null && current.blockedUntil() != null) {
          throw new BlockedSignal(current.blockedUntil());
        }

        Instant started =
            current == null ? now : current.windowStartedAt();

        int attempts =
            current == null ? 1 : current.attempts() + 1;

        Instant blockedUntil = attempts >= limit
            ? now.plus(properties.lockDuration())
            : null;

        return new AttemptState(attempts, started, blockedUntil);
      });

      return updated.windowStartedAt();

    } catch (BlockedSignal signal) {
      // Metric and log side effects happen outside the per-key lock.
      throw rejector.reject(
          operation,
          scope,
          Duration.between(now, signal.blockedUntil)
      );
    }
  }

  /**
   * Gives back one attempt, unless a newer window has started.
   */
  void release(String key, Instant windowStartedAt) {
    states.asMap().computeIfPresent(key, (ignored, state) -> {
      // A newer sequence does not belong to this attempt.
      if (!state.windowStartedAt().equals(windowStartedAt)) {
        return state;
      }

      int attempts = state.attempts() - 1;

      if (attempts < 1) {
        return null;
      }

      return new AttemptState(attempts, state.windowStartedAt(), null);
    });
  }

  void reset(String key) {
    states.invalidate(key);
  }

  /**
   * Traverses all keys; intended for occasional operations only.
   */
  void removeByPrefix(String prefix) {
    states.asMap()
        .keySet()
        .removeIf(key -> key.startsWith(prefix));
  }

  /**
   * Returns the state if it is still active, or null if its block or
   * failure window has expired and a new sequence should begin.
   */
  private AttemptState activeState(AttemptState previous, Instant now) {
    if (previous == null) {
      return null;
    }

    if (previous.blockedUntil() != null) {
      return now.isBefore(previous.blockedUntil())
          ? previous
          : null;
    }

    boolean windowExpired = !now.isBefore(
        previous.windowStartedAt()
            .plus(properties.failureWindow())
    );

    return windowExpired ? null : previous;
  }

  private record AttemptState(
      int attempts,
      Instant windowStartedAt,
      Instant blockedUntil
  ) {
  }

  /**
   * Internal signal used to leave the atomic computation without changing
   * the stored state. Carries no stack trace.
   */
  private static final class BlockedSignal extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final transient Instant blockedUntil;

    BlockedSignal(Instant blockedUntil) {
      super(null, null, false, false);
      this.blockedUntil = blockedUntil;
    }
  }
}
