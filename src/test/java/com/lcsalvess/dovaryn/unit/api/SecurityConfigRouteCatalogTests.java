package com.lcsalvess.dovaryn.unit.api;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Security configuration route catalog contracts")
class SecurityConfigRouteCatalogTests {

  private static final Path SECURITY_CONFIG_SOURCE =
      Path.of(
          "src/main/java/com/lcsalvess/dovaryn/config/security/SecurityConfig.java"
      );

  private static final Pattern STRING_LITERAL =
      Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");

  private static final String API_PATH_PREFIX = "/api/";

  @Test
  @DisplayName("Should use API route catalog instead of hardcoded API paths")
  void shouldUseApiRouteCatalogInsteadOfHardcodedApiPaths()
      throws IOException {

    assertTrue(
        Files.isRegularFile(SECURITY_CONFIG_SOURCE),
        "SecurityConfig source file must be available"
    );

    String source = Files.readString(
        SECURITY_CONFIG_SOURCE,
        StandardCharsets.UTF_8
    );

    List<String> hardcodedApiPaths =
        findHardcodedApiPaths(source);

    assertTrue(
        hardcodedApiPaths.isEmpty(),
        "SecurityConfig must use ApiRouteCatalog instead of hardcoded "
            + "API paths: " +
            hardcodedApiPaths
    );
  }

  private static List<String> findHardcodedApiPaths(String source) {
    List<String> paths = new ArrayList<>();

    Matcher matcher = STRING_LITERAL.matcher(source);

    while (matcher.find()) {
      String literal = matcher.group(1);

      if (literal.startsWith(API_PATH_PREFIX)) {
        paths.add(literal);
      }
    }

    return paths;
  }
}
