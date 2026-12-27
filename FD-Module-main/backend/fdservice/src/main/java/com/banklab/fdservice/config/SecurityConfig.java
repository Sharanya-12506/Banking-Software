package com.banklab.fdservice.config;

import java.io.IOException;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Savings accounts need the customer service's login token (JwtAuthenticationFilter), and moving
 * the business clock or running batch jobs needs an ADMIN token; the other FD endpoints still
 * permit everything until the FD screens get a login. CORS is wired through Spring
 * Security itself (not a plain WebMvcConfigurer) so the security filter chain
 * doesn't block the frontend's preflight requests before they reach the
 * controller — same pattern as last semester's lab setup.
 */
@Configuration
public class SecurityConfig {

    @Value("${fd.cors.allowed-origins}")
    private String[] allowedOrigins;

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticationFilter jwt) throws Exception {
        return http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/savings-accounts", "/savings-accounts/**").authenticated()
                        // Time travel (moving the business date, end of day, batch runs) is for admins only;
                        // every screen may still read today's business date.
                        .requestMatchers(HttpMethod.GET, "/business-clock").permitAll()
                        .requestMatchers("/business-clock", "/business-clock/**", "/batch-jobs/**").hasRole("ADMIN")
                        // Customers see and use their own FDs (renew and withdraw without approval; opening goes through
                        // /fd-open-requests and a staff approval); staff act on any FD; batch and business clock are admin-only.
                        .requestMatchers(HttpMethod.POST, "/fd-open-requests").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.POST, "/fd-open-requests/*/cancel").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.POST, "/fd-open-requests/*/approve", "/fd-open-requests/*/reject").hasAnyRole("BANK_OFFICER", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/fd-open-requests").hasAnyRole("CUSTOMER", "BANK_OFFICER", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/fd-accounts").hasAnyRole("BANK_OFFICER", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/fd-accounts").hasAnyRole("CUSTOMER", "BANK_OFFICER", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/fd-accounts/*").hasAnyRole("CUSTOMER", "BANK_OFFICER", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/fd-accounts/*/transactions").hasAnyRole("CUSTOMER", "BANK_OFFICER", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/fd-accounts/*/statements").hasAnyRole("CUSTOMER", "BANK_OFFICER", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/fd-accounts/*/withdrawal-quote").hasAnyRole("CUSTOMER", "BANK_OFFICER", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/fd-accounts/*/withdraw").hasAnyRole("CUSTOMER", "BANK_OFFICER", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/fd-accounts/*/renew").hasAnyRole("CUSTOMER", "BANK_OFFICER", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/fd-accounts/*/interest-calculations").hasAnyRole("BANK_OFFICER", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/fd-accounts/*/close-matured").hasAnyRole("CUSTOMER", "BANK_OFFICER", "ADMIN")
                        .requestMatchers("/gl-accounts/**").hasAnyRole("BANK_OFFICER", "ADMIN")
                        .requestMatchers("/report/fd-summary").hasAnyRole("BANK_OFFICER", "ADMIN")
                        .requestMatchers("/report/**").authenticated()
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) -> writeError(res, HttpServletResponse.SC_UNAUTHORIZED,
                                "UNAUTHORIZED", "Sign in on the portal first"))
                        .accessDeniedHandler((req, res, ex) -> writeError(res, HttpServletResponse.SC_FORBIDDEN,
                                "ADMIN_ONLY", "Only an admin can change the business date or run batch jobs")))
                .addFilterBefore(jwt, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    private static void writeError(HttpServletResponse res, int status, String code, String message) throws IOException {
        res.setStatus(status);
        res.setContentType("application/json");
        res.getWriter().write("{\"code\":\"" + code + "\",\"message\":\"" + message + "\"}");
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of(allowedOrigins));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
