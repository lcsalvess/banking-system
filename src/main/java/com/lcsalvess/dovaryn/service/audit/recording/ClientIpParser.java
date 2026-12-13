package com.lcsalvess.dovaryn.service.audit.recording;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Converts client IP strings into {@link InetAddress} values for audit events.
 *
 * <p>Only numeric IPv4 and IPv6 literals are accepted, so parsing never
 * triggers a hostname resolution.
 */
public final class ClientIpParser {

  private static final Logger log =
      LoggerFactory.getLogger(ClientIpParser.class);

  private static final Pattern IPV4_LITERAL = Pattern.compile(
      "^(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)"
          + "(?:\\.(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}$"
  );

  private static final Pattern IPV6_LITERAL =
      Pattern.compile("[0-9A-Fa-f:.]+");

  private ClientIpParser() {
  }

  /**
   * Converts a numeric IPv4 or IPv6 literal into an InetAddress without
   * performing hostname resolution. Missing or invalid values are omitted
   * from the audit record.
   *
   * @param clientIp the raw client IP value, possibly {@code null} or invalid
   * @return the parsed address, or {@code null} when the value is not a literal
   */
  public static InetAddress parse(String clientIp) {
    if (clientIp == null || clientIp.isBlank()) {
      return null;
    }

    try {
      if (IPV4_LITERAL.matcher(clientIp).matches()) {
        String[] octets = clientIp.split("\\.", -1);
        byte[] address = new byte[4];

        for (int i = 0; i < octets.length; i++) {
          address[i] = (byte) Integer.parseInt(octets[i]);
        }

        return InetAddress.getByAddress(address);
      }

      if (clientIp.indexOf(':') >= 0
          && IPV6_LITERAL.matcher(clientIp).matches()) {
        return InetAddress.getByName(clientIp);
      }
    } catch (UnknownHostException ignored) {
      log.debug("Ignoring invalid IP address in audit event");
      return null;
    }

    log.debug("Ignoring non-literal IP address in audit event");
    return null;
  }
}
