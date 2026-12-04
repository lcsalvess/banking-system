package com.lcsalvess.bankingsystem.properties.audit;

import java.util.Base64;
import org.jspecify.annotations.NonNull;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for audit username pseudonymization.
 *
 * @param key the Base64-encoded secret key used for HMAC generation
 */
@ConfigurationProperties(prefix = "banking.audit.pseudonymization")
public record AuditPseudonymizationProperties(
    String key
) {

  private static final int MIN_KEY_BYTES = 32;

  public AuditPseudonymizationProperties {
    if (key == null || key.isBlank()) {
      throw new IllegalArgumentException(
          "The audit pseudonymization key is required."
      );
    }

    // An unresolved ${...} placeholder reaches the binder as literal text.
    if (key.contains("${")) {
      throw new IllegalArgumentException(
          "The audit pseudonymization key is an unresolved placeholder. "
              + "Check that the environment variable is defined."
      );
    }

    byte[] keyBytes;

    try {
      keyBytes = Base64.getDecoder().decode(key);
    } catch (IllegalArgumentException exception) {
      // The cause is omitted on purpose: its message could echo key content.
      throw new IllegalArgumentException(
          "The audit pseudonymization key must be valid Base64."
      );
    }

    if (keyBytes.length < MIN_KEY_BYTES) {
      throw new IllegalArgumentException(
          "The audit pseudonymization key must contain at least 256 bits."
      );
    }
  }

  /**
   * Prevents the secret key from being exposed in logs.
   */
  @Override
  public @NonNull String toString() {
    return "AuditPseudonymizationProperties[key=[REDACTED]]";
  }
}
