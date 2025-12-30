package com.spring.logitrack.config;

import com.spring.logitrack.security.JwtAuthenticationFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final com.spring.logitrack.security.KeycloakJwtAuthenticationConverter keycloakJwtAuthenticationConverter;

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration authenticationConfiguration) throws Exception {
        return authenticationConfiguration.getAuthenticationManager();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

                .authorizeHttpRequests(auth -> auth

                        // PUBLIC ENDPOINTS
                        .requestMatchers("/api/register", "/api/login", "/api/auth/**", "/api/test/elastic/**", "/api/log").permitAll()

                        // PUBLIC PRODUCT GET
                        .requestMatchers(HttpMethod.GET, "/api/products/**").permitAll()

                        // PRODUCTS – ADMIN ONLY (POST, PUT, DELETE, PATCH)
                        .requestMatchers("/api/products/**").hasRole("ADMIN")

                        // USERS – ADMIN ONLY
                        .requestMatchers("/api/users/**").hasRole("ADMIN")

                        // WAREHOUSES – MANAGER + ADMIN
                        .requestMatchers("/api/warehouses/**")
                        .hasAnyRole("WAREHOUSE_MANAGER", "ADMIN")

                        // INVENTORIES – MANAGER + ADMIN
                        .requestMatchers("/api/inventories/**")
                        .hasAnyRole("WAREHOUSE_MANAGER", "ADMIN")

                        // SHIPMENTS – MANAGER + ADMIN
                        .requestMatchers("/api/shipments/**")
                        .hasAnyRole("WAREHOUSE_MANAGER", "ADMIN")

                        // BACKORDERS – MANAGER + ADMIN
                        .requestMatchers("/api/backorders/**")
                        .hasAnyRole("WAREHOUSE_MANAGER", "ADMIN")

                        // PURCHASE ORDERS – MANAGER + ADMIN
                        .requestMatchers("/api/purchase-orders/**")
                        .hasAnyRole("WAREHOUSE_MANAGER", "ADMIN")

                        // SIMPLE ORDERS – MANAGER + ADMIN
                        .requestMatchers("/api/simpleorders/**")
                        .hasAnyRole("WAREHOUSE_MANAGER", "ADMIN")

                        // SALES ORDERS – CLIENT + MANAGER + ADMIN
                        .requestMatchers("/api/sales-orders/**")
                        .hasAnyRole("CLIENT","WAREHOUSE_MANAGER","ADMIN")

                        // ANYTHING ELSE → authenticated
                        .anyRequest().authenticated()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(keycloakJwtAuthenticationConverter))
                        .bearerTokenResolver(new BearerTokenResolver() {
                            private final DefaultBearerTokenResolver defaultResolver = new DefaultBearerTokenResolver();
                            @Override
                            public String resolve(HttpServletRequest request) {
                                if (SecurityContextHolder.getContext().getAuthentication() != null &&
                                    SecurityContextHolder.getContext().getAuthentication().isAuthenticated()) {
                                    System.out.println("⏭️ Resource Server - Skipping resolver, already authenticated");
                                    return null;
                                }
                                String token = defaultResolver.resolve(request);
                                System.out.println("🔍 Resource Server - Resolved token: " + (token != null));
                                return token;
                            }
                        })
                );

        http.addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
