package com.banklab.calculator.security;

import com.banklab.calculator.dto.ErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.util.List;

/**
 * Who may call what (Lab L3 / L10):
 *  - login, health check and Swagger are open
 *  - the FD Calculator itself (categories, active FD products, calculate) is open to guests and every role
 *  - the customer's own profile categories and saved reports (/api/fd/my-categories, /api/fd/report/**)
 *    are for CUSTOMER only -> BANK_OFFICER / ADMIN get 403
 *  - no token or a wrong token on a protected route -> 401
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticationFilter jwtFilter,
                                            ObjectMapper mapper) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/auth/login", "/actuator/health/**", "/v3/api-docs/**",
                                "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/fd/categories", "/api/fd/products").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/fd/calculate").permitAll()
                        .requestMatchers("/api/fd/**").hasRole("CUSTOMER")
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((req, res, e) -> write(mapper, res, 401,
                                new ErrorResponse("UNAUTHORIZED", "Please log in first.", List.of())))
                        .accessDeniedHandler((req, res, e) -> write(mapper, res, 403,
                                new ErrorResponse("FORBIDDEN",
                                        "Access denied. Profile categories and saved FD reports are only for customers.", List.of()))))
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    private static void write(ObjectMapper mapper, jakarta.servlet.http.HttpServletResponse res,
                              int status, ErrorResponse body) throws java.io.IOException {
        res.setStatus(status);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        mapper.writeValue(res.getOutputStream(), body);
    }
}
