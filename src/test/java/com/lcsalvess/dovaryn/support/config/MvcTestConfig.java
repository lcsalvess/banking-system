package com.lcsalvess.dovaryn.support.config;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;

/**
 * Provides shared configuration for MVC slice tests.
 *
 * <p>Combines exception handling components and security mocks
 * to avoid repetitive imports across MVC test classes.
 */
@TestConfiguration(proxyBeanMethods = false)
@Import({
    ExceptionHandlersConfig.class,
    SecurityMocksConfig.class
})
public class MvcTestConfig {
}
