package com.lcsalvess.dovaryn.service.security.ratelimit;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.lcsalvess.dovaryn.exception.security.RateLimitOperation;
import com.lcsalvess.dovaryn.exception.security.RateLimitScope;
import com.lcsalvess.dovaryn.properties.security.LoginRateLimitProperties;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.TimeMeter;
import io.github.bucket4j.caffeine.Bucket4jCaffeine;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Token bucket limiter applied per client IP.
 */
final class IpRateLimiter {

  private static final Duration BUCKET_RETENTION_AFTER_REFILL =
      Duration.ofSeconds(30);

  private static final String UNKNOWN_IP = "unknown";
  private static final String INVALID_IP = "invalid";

  // Acceptable text for IPv4/IPv6 addresses. Invalid values share one bucket
  // to avoid excessively large keys and log injection.
  private static final Pattern IP_TEXT =
      Pattern.compile("[0-9A-Za-z:.%-]{1,64}");

  private final LoginRateLimitProperties properties;
  private final RateLimitRejector rejector;
  private final ProxyManager<String> bucketManager;

  IpRateLimiter(
      LoginRateLimitProperties properties,
      Clock clock,
      RateLimitRejector rejector
  ) {
    this.properties = properties;
    this.rejector = rejector;

    this.bucketManager = Bucket4jCaffeine
        .<String>builderFor(
            Caffeine.newBuilder()
                .maximumSize(properties.maximumTrackedKeys())
        )
        .clientClock(toTimeMeter(clock))
        .expirationAfterWrite(
            ExpirationAfterWriteStrategy
                .basedOnTimeForRefillingBucketUpToMax(
                    BUCKET_RETENTION_AFTER_REFILL
                )
        )
        .build();
  }

  /**
   * Consumes one token for the client IP or throws a rate limit rejection.
   *
   * @return the normalized IP, safe to be used in keys
   */
  String consume(String clientIp) {
    String ip = normalize(clientIp);

    Bucket bucket = bucketManager.getProxy(
        "ip:" + ip,
        this::createBucketConfiguration
    );

    ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);

    if (!probe.isConsumed()) {
      throw rejector.reject(
          RateLimitOperation.LOGIN,
          RateLimitScope.CLIENT_IP,
          Duration.ofNanos(probe.getNanosToWaitForRefill())
      );
    }

    return ip;
  }

  private BucketConfiguration createBucketConfiguration() {
    Bandwidth limit = Bandwidth.builder()
        .capacity(properties.ipCapacity())
        .refillGreedy(
            properties.ipCapacity(),
            properties.ipRefillPeriod()
        )
        .build();

    return BucketConfiguration.builder()
        .addLimit(limit)
        .build();
  }

  private static String normalize(String clientIp) {
    if (clientIp == null || clientIp.isBlank()) {
      return UNKNOWN_IP;
    }

    String ip = clientIp.trim();

    return IP_TEXT.matcher(ip).matches() ? ip : INVALID_IP;
  }

  private static TimeMeter toTimeMeter(Clock clock) {
    return new TimeMeter() {

      @Override
      public long currentTimeNanos() {
        return TimeUnit.MILLISECONDS.toNanos(clock.millis());
      }

      @Override
      public boolean isWallClockBased() {
        return true;
      }
    };
  }
}
