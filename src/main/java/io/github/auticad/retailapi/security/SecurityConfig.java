package io.github.auticad.retailapi.security;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

import java.io.IOException;
import java.time.Clock;
import java.util.Map;

/**
 * Sicurezza dell'applicazione: sessione con cookie HttpOnly, protezione CSRF, password con BCrypt, intestazioni di sicurezza.
 *
 * La scelta della sessione (invece dei token JWT) è voluta: il browser tiene il cookie senza che JavaScript possa leggerlo
 * (HttpOnly), il server può invalidarla subito, e non ci sono token da custodire nel localStorage.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    /** Content-Security-Policy: la pagina può caricare risorse solo da sé stessa e collegarsi solo al proprio server. */
    static final String CSP = "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; "
            + "img-src 'self' data:; font-src 'self' data:; connect-src 'self'; object-src 'none'; "
            + "base-uri 'self'; form-action 'self'; frame-ancestors 'none'";

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        // prefisso {bcrypt} nell'hash: un domani si può passare ad altro algoritmo senza invalidare le password esistenti
        return new DelegatingPasswordEncoder("bcrypt", Map.of("bcrypt", new BCryptPasswordEncoder(12)));
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) {
        // Applicazione a pagina singola: il token CSRF sta in un cookie leggibile da JavaScript (XSRF-TOKEN)
        // e il front-end lo rimanda nell'intestazione X-XSRF-TOKEN a ogni richiesta che modifica qualcosa.
        CsrfTokenRequestAttributeHandler csrfHandler = new CsrfTokenRequestAttributeHandler();
        csrfHandler.setCsrfRequestAttributeName(null);       // il token viene caricato subito e il cookie è sempre presente

        http
                .csrf(csrf -> csrf
                        .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .csrfTokenRequestHandler(csrfHandler))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/api/auth/csrf").permitAll()
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())            // i file statici dell'interfaccia non contengono dati
                .formLogin(form -> form
                        .loginProcessingUrl("/api/auth/login")
                        .successHandler((req, res, auth) -> json(res, HttpStatus.OK, Map.of("username", auth.getName())))
                        .failureHandler((req, res, ex) -> json(res, HttpStatus.UNAUTHORIZED,
                                // stesso messaggio per utente inesistente, password errata e account bloccato
                                Map.of("error", "Credenziali non valide oppure account temporaneamente bloccato.")))
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/api/auth/logout")
                        .logoutSuccessHandler((req, res, auth) -> res.setStatus(HttpStatus.NO_CONTENT.value()))
                        .deleteCookies("RETAIL_SESSION"))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
                        .accessDeniedHandler((req, res, e) -> json(res, HttpStatus.FORBIDDEN,
                                Map.of("error", "Operazione non consentita per il tuo ruolo."))))
                .sessionManagement(session -> session.sessionFixation(fix -> fix.changeSessionId()))
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives(CSP))
                        .frameOptions(frame -> frame.deny())
                        .referrerPolicy(ref -> ref.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                        // il microfono serve all'assistente vocale (solo pagine di questo sito); camera e posizione no
                        .permissionsPolicyHeader(p -> p.policy("microphone=(self), camera=(), geolocation=()"))
                        .httpStrictTransportSecurity(Customizer.withDefaults()))
                .httpBasic(basic -> basic.disable());
        return http.build();
    }

    private static void json(HttpServletResponse res, HttpStatus status, Map<String, String> body) throws IOException {
        res.setStatus(status.value());
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding("UTF-8");
        StringBuilder sb = new StringBuilder("{");
        body.forEach((k, v) -> sb.append('"').append(k).append("\":\"").append(v.replace("\"", "\\\"")).append('"'));
        res.getWriter().write(sb.append('}').toString());
    }
}
