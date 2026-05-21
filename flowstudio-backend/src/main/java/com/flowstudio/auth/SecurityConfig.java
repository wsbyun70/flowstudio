package com.flowstudio.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Security setup (Spring Security 5.7 / Boot 2.7):
 *
 * - CSRF disabled — PoC simplicity. Real product would enable CookieCsrfTokenRepository.
 * - Session-based authentication (Spring Security default).
 * - HTTP Basic enabled so integration tests can authenticate via TestRestTemplate.withBasicAuth.
 * - Form login disabled — login happens via JSON POST /api/auth/login.
 * - 401 on unauthorized (not a redirect — REST-style).
 * - Public endpoints: /api/auth/login (POST), /api/auth/me (GET).
 *   /api/auth/me returns 401 when not authenticated, so client can probe session state.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .csrf().disable()
                .cors().and()
                .authorizeRequests()
                    .antMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                    .antMatchers(HttpMethod.GET, "/api/auth/me").permitAll()
                    .antMatchers("/api/**").authenticated()
                    .antMatchers("/ws/**").authenticated()
                    .anyRequest().permitAll()
                .and()
                .httpBasic().and()
                .formLogin().disable()
                .exceptionHandling()
                    .authenticationEntryPoint((req, res, ex) -> res.setStatus(401));
        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }
}
