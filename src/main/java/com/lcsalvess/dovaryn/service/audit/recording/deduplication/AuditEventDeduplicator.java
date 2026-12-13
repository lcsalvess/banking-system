package com.lcsalvess.dovaryn.service.audit.recording.deduplication;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.Optional;

/**
 * Suppresses repeated audit events inside a time window.
 *
 * <p>The audit table is append-only, so events that a client can produce at
 * will (rate-limit blocks and HTTP client errors) are recorded once per key
 * within the window. Each category has its own cache, so a flood in one
 * category cannot evict the keys of the other.
 *
 * <p>The caller reserves a key before writing and releases the reservation
 * when the write fails, so a failed write does not suppress the next attempt.
 * Repeats are counted in {@value #DEDUPLICATED_METRIC}.
 */
public final class AuditEventDeduplicator {

  static final String DEDUPLICATED_METRIC = "audit.detached.deduplicated";

  static final Duration BLOCKED_DEDUPLICATION_WINDOW = Duration.ofMinutes(1);
  static final long BLOCKED_DEDUPLICATION_MAX_KEYS = 10_000;

  static final Duration HTTP_FAILURE_DEDUPLICATION_WINDOW =
      Duration.ofMinutes(1);
  static final long HTTP_FAILURE_DEDUPLICATION_MAX_KEYS = 10_000;

  /**
   * Kinds of events that are deduplicated, each with its own window.
   */
  public enum Category {
    LOGIN_BLOCK,
    HTTP_FAILURE
  }

  private final Counter deduplicated;
  private final Cache<String, Object> recentBlocks;
  private final Cache<String, Object> recentHttpFailures;

  public AuditEventDeduplicator(MeterRegistry meterRegistry, Ticker ticker) {
    this.deduplicated = Counter.builder(DEDUPLICATED_METRIC)
        .description("Audit events skipped as repeats within the window")
        .register(meterRegistry);

    this.recentBlocks = Caffeine.newBuilder()
        .ticker(ticker)
        .expireAfterWrite(BLOCKED_DEDUPLICATION_WINDOW)
        .maximumSize(BLOCKED_DEDUPLICATION_MAX_KEYS)
        .build();

    this.recentHttpFailures = Caffeine.newBuilder()
        .ticker(ticker)
        .expireAfterWrite(HTTP_FAILURE_DEDUPLICATION_WINDOW)
        .maximumSize(HTTP_FAILURE_DEDUPLICATION_MAX_KEYS)
        .build();
  }

  /**
   * Tries to reserve the key for the category's window.
   *
   * @param category the kind of event being recorded
   * @param key      the deduplication key
   * @return the reservation, or empty when the key was already reserved
   * inside the window (the repeat is counted)
   */
  public Optional<Reservation> tryReserve(Category category, String key) {
    Cache<String, Object> cache = cacheOf(category);
    Object token = new Object();

    if (cache.asMap().putIfAbsent(key, token) != null) {
      deduplicated.increment();
      return Optional.empty();
    }

    return Optional.of(new Reservation(cache, key, token));
  }

  /**
   * Client errors can be produced at will, and the audit table is
   * append-only. Only the first occurrence of the same failure (actor, IP,
   * endpoint, status, reason) within the window is recorded.
   *
   * <p>401 is excluded: it is only recorded for the login endpoint, where
   * failed attempts are already bounded by the rate limiter and each one
   * has its own LOGIN_FAILURE event. Successes and server errors are
   * never deduplicated.
   */
  public static boolean isDeduplicableFailure(int httpStatus) {
    return httpStatus >= 400
        && httpStatus < 500
        && httpStatus != 401;
  }

  private Cache<String, Object> cacheOf(Category category) {
    return switch (category) {
      case LOGIN_BLOCK -> recentBlocks;
      case HTTP_FAILURE -> recentHttpFailures;
    };
  }

  /**
   * A reserved deduplication key. Releasing it makes the key available again.
   */
  public static final class Reservation {

    private final Cache<String, Object> cache;
    private final String key;
    private final Object token;

    private Reservation(
        Cache<String, Object> cache,
        String key,
        Object token
    ) {
      this.cache = cache;
      this.key = key;
      this.token = token;
    }

    /**
     * Frees the key, but only if this reservation still owns it.
     */
    public void release() {
      cache.asMap().remove(key, token);
    }
  }
}
