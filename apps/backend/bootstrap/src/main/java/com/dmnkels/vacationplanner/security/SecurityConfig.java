package com.dmnkels.vacationplanner.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * OAuth2 Resource Server: alle API-Routen verlangen ein gültiges JWT von Keycloak
 * (Realm 'vacation-planner'). Token werden stateless validiert (keine Server-Sessions).
 *
 * <p>Öffentlich bleiben nur Health/Info, die Prometheus-Metriken (nur intern erreichbar, der
 * Reverse-Proxy reicht sie nicht nach außen) und OpenAPI/Swagger. Die Zugriffsrechte pro Trip
 * (OWNER/EDITOR/VIEWER) prüfen die Controller über den Port {@code TripAccess} (ADR-0007).
 *
 * <p>Details: ADR-0006.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String[] PUBLIC = {
            "/actuator/health/**",
            "/actuator/info",
            "/actuator/prometheus",
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/api/v1/client-config", // Fehlerberichte der App schon vor der Anmeldung (ADR-0027)
            "/api/v1/previews/**" // Link-Vorschau für Chat-Apps: nur Titel der Reise, siehe TripPreviewController
    };

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, JwtAuthenticationConverter jwtConverter) throws Exception {
        http
                .cors(Customizer.withDefaults()) // nutzt die Bean 'corsConfigurationSource'
                // stateless Bearer-Token, keine Cookies → CSRF-Schutz nicht nötig
                .csrf(csrf -> csrf.disable())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC).permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtConverter)));
        return http.build();
    }

    /** Übersetzt Keycloak-Realm-Rollen ({@code realm_access.roles}) in {@code ROLE_*}-Authorities. */
    @Bean
    JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(SecurityConfig::realmRoles);
        return converter;
    }

    private static Collection<GrantedAuthority> realmRoles(Jwt jwt) {
        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        if (realmAccess == null || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
            return List.of();
        }
        return roles.stream()
                .map(String::valueOf)
                .<GrantedAuthority>map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                .toList();
    }

    /**
     * CORS nur für den direkten Dev-Zugriff (Frontend auf :5173 → Backend). Hinter dem
     * Reverse-Proxy (Single-Origin) und über den Vite-Proxy ist CORS nicht nötig: Das Backend
     * übernimmt Scheme und Host aus den X-Forwarded-*-Headern ({@code server.forward-headers-strategy})
     * und behandelt die Anfrage als gleich-original. Eine öffentliche Herkunft lässt sich zusätzlich
     * über {@code app.cors.allowed-origins} erlauben.
     */
    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins:http://localhost:5173}") List<String> allowedOrigins) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(allowedOrigins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "If-Match", "Idempotency-Key"));
        config.setExposedHeaders(List.of("Idempotent-Replay", "Retry-After"));
        config.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }

    /**
     * Optional: prüft zusätzlich den Token-Aussteller. Aktiv nur, wenn {@code app.security.issuer}
     * (Env {@code APP_SECURITY_ISSUER}) gesetzt ist – im LAN variiert der Issuer je nach Hostname,
     * deshalb ist es kein Default. Produktiv unbedingt setzen (der NAS-Stack setzt ihn aus {@code APP_URL}, #77).
     * Zusätzlich muss das Token für den Client der App ausgestellt sein ({@code azp}).
     */
    @Bean
    @ConditionalOnProperty("app.security.issuer")
    JwtDecoder issuerValidatingJwtDecoder(
            @Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}") String jwkSetUri,
            @Value("${app.security.issuer}") String issuer,
            @Value("${app.security.client-id:vacation-frontend}") String clientId) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer), authorizedParty(clientId)));
        return decoder;
    }

    /**
     * Nur Tokens, die Keycloak für den Client der App ausgestellt hat ({@code azp}, #77). Sonst würde jedes Token
     * des Realms akzeptiert, z. B. eines für die Account-Konsole. Leerer {@code client-id} schaltet die Prüfung ab.
     */
    static OAuth2TokenValidator<Jwt> authorizedParty(String clientId) {
        return jwt -> clientId == null || clientId.isBlank() || clientId.equals(jwt.getClaimAsString("azp"))
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token",
                        "Token wurde nicht für diese App ausgestellt (azp).", null));
    }
}
