package com.lcsalvess.dovaryn.service.audit.recording.pseudonymization;

import com.lcsalvess.dovaryn.properties.audit.AuditPseudonymizationProperties;
import com.lcsalvess.dovaryn.service.audit.recording.event.DetachedAuditRecord;
import com.lcsalvess.dovaryn.util.normalization.UsernameNormalizer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Generates deterministic pseudonyms for usernames used in failed
 * authentication audit events.
 */
@Component
public final class AuditUsernamePseudonymizer {

  private static final String HMAC_ALGORITHM = "HmacSHA256";
  private static final String DOMAIN_SEPARATOR =
      "banking-system:audit:login-username:v1:";
  private static final String IDENTIFIER_PREFIX = "hmac-sha256:v1:";

  private final SecretKey secretKey;

  public AuditUsernamePseudonymizer(
      AuditPseudonymizationProperties properties
  ) {
    byte[] keyBytes = Base64.getDecoder().decode(properties.key());

    this.secretKey = new SecretKeySpec(
        keyBytes,
        HMAC_ALGORITHM
    );

    // Fail during startup if the required algorithm is unavailable.
    try {
      Mac.getInstance(HMAC_ALGORITHM);
    } catch (GeneralSecurityException exception) {
      throw new IllegalStateException(
          "HMAC-SHA-256 is not available.",
          exception
      );
    }
  }

  /**
   * Generates a deterministic pseudonym for the supplied username.
   *
   * @param username the username supplied during authentication
   * @return the HMAC-based pseudonym, or UNKNOWN for a missing username
   */
  public String pseudonymize(String username) {
    String normalizedUsername = UsernameNormalizer.normalize(username);

    if (normalizedUsername == null || normalizedUsername.isBlank()) {
      return DetachedAuditRecord.UNKNOWN_ENTITY_ID;
    }

    try {
      Mac mac = Mac.getInstance(HMAC_ALGORITHM);
      mac.init(secretKey);

      byte[] input = (
          DOMAIN_SEPARATOR + normalizedUsername
      ).getBytes(StandardCharsets.UTF_8);

      byte[] digest = mac.doFinal(input);

      return IDENTIFIER_PREFIX
          + Base64.getUrlEncoder()
          .withoutPadding()
          .encodeToString(digest);

    } catch (GeneralSecurityException exception) {
      throw new IllegalStateException(
          "Could not generate the audit username pseudonym.",
          exception
      );
    }
  }
}
