package com.lcsalvess.dovaryn.support.config;

import com.lcsalvess.dovaryn.config.time.ClockConfig;
import com.lcsalvess.dovaryn.service.security.authentication.CustomUserDetailsService;
import com.lcsalvess.dovaryn.service.security.jwt.JwtService;
import com.lcsalvess.dovaryn.web.security.handler.RestAuthenticationEntryPoint;
import org.mockito.Mockito;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

@TestConfiguration
@Import(ClockConfig.class)
public class WebMvcTestSecurityConfig {

  @Bean
  JwtService jwtService() {
    return Mockito.mock(JwtService.class);
  }

  @Bean
  CustomUserDetailsService customUserDetailsService() {
    return Mockito.mock(CustomUserDetailsService.class);
  }

  @Bean
  RestAuthenticationEntryPoint authenticationEntryPoint() {
    return Mockito.mock(RestAuthenticationEntryPoint.class);
  }
}
