package com.example.demo.config;

import com.example.demo.security.JwtAccessDeniedHandler;
import com.example.demo.security.JwtAuthenticationEntryPoint;
import com.example.demo.security.JwtAuthenticationFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

/*
 * B3.4/B4.2 (Pranjay — Authorization/RBAC Backend): this class owns both
 * layers of authorization for the module —
 *
 *   1. URL-pattern rules below (authorizeHttpRequests), which decide what's
 *      public vs. "needs any valid JWT" at the perimeter, and
 *   2. method-level @PreAuthorize checks (enabled here via
 *      @EnableMethodSecurity), which state the *specific* role a given
 *      controller/service method requires, right next to that method —
 *      see AuthController.createUser().
 *
 * Keeping both is deliberate defense in depth: even if a future edit to
 * the URL rules below is wrong or forgotten for a new endpoint, a
 * @PreAuthorize annotation on the method itself still enforces the role
 * requirement documented in the swagger contract.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /*
     * Previously this class only exposed the PasswordEncoder bean — there
     * was no SecurityFilterChain at all, so nothing was actually validating
     * incoming Bearer tokens or restricting any endpoint. This bean is the
     * piece that was missing: it wires JwtAuthenticationFilter into the
     * chain, keeps /api/auth/register and /api/auth/login public, requires
     * ADMIN for /api/auth/users, and requires (at minimum) a valid JWT for
     * anything else — matching the swagger spec's global bearerAuth
     * requirement, which only register/login opt out of.
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                     JwtAuthenticationFilter jwtAuthenticationFilter,
                                                     JwtAuthenticationEntryPoint authenticationEntryPoint,
                                                     JwtAccessDeniedHandler accessDeniedHandler) throws Exception {
        http
                .cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login",
                                "/api/auth/email-otp/send", "/api/auth/email-otp/verify").permitAll()
                        // Forgot password: signed-out users, like register and login.
                        .requestMatchers(HttpMethod.POST, "/api/auth/password-reset/send", "/api/auth/password-reset/verify",
                                "/api/auth/password-reset/complete").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/users").hasRole("ADMIN")
                        // Internal customer notices from the FD service: authenticated by X-Internal-Key in the controller.
                        .requestMatchers(HttpMethod.POST, "/api/notifications").permitAll()
                        // Internal customer read for the FD batch (automatic renewals): same X-Internal-Key check.
                        .requestMatchers(HttpMethod.GET, "/api/internal/customers/*").permitAll()
                        // ---- Customer module: coarse perimeter rules. The same rules are repeated as
                        // @PreAuthorize on each controller method, and row-level ownership
                        // (a CUSTOMER only reaching their own record) is enforced in the service layer.
                        .requestMatchers("/api/customer/profile", "/api/customer/profile/**").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/customer").hasAnyRole("BANK_OFFICER", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/customer").hasAnyRole("BANK_OFFICER", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/customer/bulk-generate").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/customer/*").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/classification").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/classification/*").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/classification/*").hasRole("ADMIN")
                        // Everything else requires at least a valid JWT, per the
                        // swagger spec's global "security: [bearerAuth: []]" requirement.
                        .anyRequest().authenticated()
                )
                .exceptionHandling(eh -> eh
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                )
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /** Lets the Angular dev server (default http://localhost:4200) call the API. Override with app.cors.allowed-origins. */
    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins:http://localhost:4200,http://127.0.0.1:4200}") String allowedOrigins) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(Arrays.asList(allowedOrigins.split(",")));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Change-Token"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }
}
