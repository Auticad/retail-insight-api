package io.github.auticad.retailapi.security;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;

/** Legge l'utente dal database. Un account bloccato o disabilitato viene rifiutato prima ancora di controllare la password. */
@Service
public class AppUserDetailsService implements UserDetailsService {

    private final JdbcClient jdbc;
    private final Clock clock;

    public AppUserDetailsService(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    private record Row(String username, String passwordHash, String role, boolean enabled, OffsetDateTime lockedUntil) {
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        Row row = jdbc.sql("SELECT username, password_hash, role, enabled, locked_until FROM app_user WHERE username = :u")
                .param("u", username == null ? "" : username.strip())
                .query((rs, n) -> new Row(rs.getString("username"), rs.getString("password_hash"), rs.getString("role"),
                        rs.getBoolean("enabled"), rs.getObject("locked_until", OffsetDateTime.class)))
                .optional()
                .orElseThrow(() -> new UsernameNotFoundException("utente sconosciuto"));
        boolean locked = row.lockedUntil() != null && row.lockedUntil().toInstant().isAfter(Instant.now(clock));
        return User.withUsername(row.username())
                .password(row.passwordHash())
                .roles(row.role())
                .disabled(!row.enabled())
                .accountLocked(locked)
                .build();
    }
}
