
package com.pennypilot.config;

import com.pennypilot.security.JwtAuthenticationFilter;
import com.pennypilot.repository.UserRepository;
import org.springframework.security.authorization.AuthorizationDecision;
import com.pennypilot.security.JwtService;
import jakarta.servlet.DispatcherType;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {


    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication(type = org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type.SERVLET)
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtService jwtService, UserRepository users,
            @Value("${app.auth.persistent:false}") boolean persistent,
            @Value("${app.lesson.web:false}") boolean lessonWeb,
            @Value("${app.web.origins:}") String webOrigins
    ) throws Exception {
        var origins = WebOrigins.allowed(lessonWeb, webOrigins);
        if (!origins.isEmpty()) {
            var cors = new CorsConfiguration();
            cors.setAllowedOrigins(origins);
            cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE"));
            cors.setAllowCredentials(true);
            cors.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Folio-Client"));
            var routes = new UrlBasedCorsConfigurationSource();
            for (String path : List.of("/api/auth/login", "/api/auth/logout", "/api/dashboard",
                    "/api/accounts", "/api/accounts/**", "/api/categories", "/api/categories/*", "/api/budgets", "/api/budgets/*", "/api/analytics/report", "/api/friends", "/api/groups", "/api/groups/**", "/api/upi/**", "/api/recurring", "/api/recurring/**", "/api/transactions", "/api/transactions/**", "/api/auth/supabase/**", "/api/auth/google", "/api/auth/google/challenge", "/api/auth/verification/**",
                    "/api/profile", "/api/profile/**", "/api/security/**", "/api/privacy/**", "/api/statements/**",
                    "/api/fx/transfers", "/api/fx/transfers/**", "/api/fx/valuation-rates",
                    "/api/auth/mfa", "/api/auth/refresh", "/api/auth/forget")) {
                routes.registerCorsConfiguration(path, cors);
            }
            http.cors(c -> c.configurationSource(routes));
        }


        http
                .csrf(csrf -> csrf.disable())

                .sessionManagement(session -> session
                        .sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())

                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(
                                (request, response, authException) ->
                                        response.sendError(
                                                HttpServletResponse.SC_UNAUTHORIZED
                                        )
                        )
                )

                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(
                                DispatcherType.ERROR
                        ).permitAll()

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/users",
                                "/api/auth/login",
                                "/api/auth/mfa",
                                "/api/auth/refresh",
                                "/api/auth/forget",
                                "/api/auth/supabase/recover",
                                "/api/auth/supabase/reset",
                                "/api/auth/supabase/signup",
                                "/api/auth/supabase/resend",
                                "/api/auth/supabase/otp",
                                "/api/auth/supabase/verify",
                                "/api/auth/supabase/login",
                                "/api/auth/google/challenge",
                                "/api/auth/google",
                                "/api/auth/verification/start",
                                "/api/auth/verification/email-registration",
                                "/api/auth/verification/email-recovery",
                                "/api/auth/verification/phone-registration",
                                "/api/auth/verification/phone-login"
                        ).permitAll()

                        .requestMatchers(HttpMethod.GET,
                                "/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness").permitAll()
                        .requestMatchers("/api/profile", "/api/profile/**", "/api/auth/**", "/api/security/**", "/api/privacy/**").authenticated()
                        .anyRequest().access((authn, context) -> new AuthorizationDecision(
                                authn.get().getPrincipal() instanceof Long id &&
                                (!persistent || users.existsByIdAndOnboardedTrue(id))))
                )

                .addFilterBefore(
                        new JwtAuthenticationFilter(jwtService),
                        UsernamePasswordAuthenticationFilter.class
                );

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
