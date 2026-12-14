package com.lcsalvess.dovaryn.support.config;

import com.lcsalvess.dovaryn.config.time.ClockConfig;
import com.lcsalvess.dovaryn.web.handler.authentication.AuthenticationExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.authorization.AuthorizationExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.business.BusinessExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.database.DataIntegrityExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.database.DatabaseExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.infrastructure.InfrastructureExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.unexpected.UnexpectedExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.validation.ValidationErrorMapper;
import com.lcsalvess.dovaryn.web.handler.validation.ValidationExceptionHandler;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;

/**
 * Provides the exception handler dependencies required by MVC slice tests.
 *
 * <p>Keeps web test configurations consistent without requiring each
 * test class to import individual handler components.
 */
@TestConfiguration(proxyBeanMethods = false)
@Import({
    ClockConfig.class,
    ValidationErrorMapper.class,
    ValidationExceptionHandler.class,
    AuthenticationExceptionHandler.class,
    AuthorizationExceptionHandler.class,
    BusinessExceptionHandler.class,
    DataIntegrityExceptionHandler.class,
    DatabaseExceptionHandler.class,
    InfrastructureExceptionHandler.class,
    UnexpectedExceptionHandler.class
})
public class ExceptionHandlersConfig {
}
