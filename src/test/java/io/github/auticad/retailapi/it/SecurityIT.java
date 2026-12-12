package io.github.auticad.retailapi.it;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
class SecurityIT extends AbstractIT {

    @Test
    void withoutLoginTheApiAnswers401ButHealthIsPublic() throws Exception {
        mvc.perform(get("/api/menu")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void loginWithoutCsrfTokenIsRefused() throws Exception {
        mvc.perform(post("/api/auth/login").param("username", "mario").param("password", TestDb.USER_PASSWORD))
                .andExpect(status().isForbidden());
    }

    @Test
    void loginSucceedsWithTheRightPasswordAndRevealsNothingWhenWrong() throws Exception {
        mvc.perform(post("/api/auth/login").with(csrf()).param("username", "mario").param("password", TestDb.USER_PASSWORD))
                .andExpect(status().isOk()).andExpect(jsonPath("$.username").value("mario"));
        String wrongPassword = mvc.perform(post("/api/auth/login").with(csrf()).param("username", "mario").param("password", "sbagliata-sbagliata"))
                .andExpect(status().isUnauthorized()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        String unknownUser = mvc.perform(post("/api/auth/login").with(csrf()).param("username", "nessuno").param("password", "sbagliata-sbagliata"))
                .andExpect(status().isUnauthorized()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(wrongPassword).as("stesso messaggio per utente noto e ignoto").isEqualTo(unknownUser);
    }

    @Test
    void afterFiveFailuresTheAccountIsLockedEvenWithTheRightPassword() throws Exception {
        ensureUser("lockme", "Lock-test-pw-12345");
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/login").with(csrf()).param("username", "lockme").param("password", "sbagliata-" + i))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/auth/login").with(csrf()).param("username", "lockme").param("password", "Lock-test-pw-12345"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void passwordsAreStoredOnlyAsBcryptHashes() {
        String hash = jdbc.sql("SELECT password_hash FROM app_user WHERE username = 'mario'").query(String.class).single();
        assertThat(hash).startsWith("{bcrypt}").doesNotContain(TestDb.USER_PASSWORD);
    }

    @Test
    void plainUsersCannotUseAdminOperationsButAdminsCan() throws Exception {
        String sale = "{\"sku\":\"GI-06\",\"quantity\":1}";
        mvc.perform(post("/api/pos/sale").with(user("mario").roles("USER")).with(csrf()).contentType("application/json").content(sale))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/docs/index").with(user("mario").roles("USER")).with(csrf()).contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/pos/sale").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(sale))
                .andExpect(status().isOk());
    }

    @Test
    void stateChangingRequestsNeedTheCsrfToken() throws Exception {
        mvc.perform(post("/api/pos/sale").with(user("admin").roles("ADMIN")).contentType("application/json").content("{\"sku\":\"GI-06\",\"quantity\":1}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void securityHeadersAreSet() throws Exception {
        mvc.perform(get("/api/menu").with(user("mario").roles("USER")))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Content-Security-Policy", org.hamcrest.Matchers.containsString("connect-src 'self'")))
                .andExpect(header().string("Permissions-Policy", org.hamcrest.Matchers.containsString("microphone=(self)")))
                .andExpect(content().contentTypeCompatibleWith("application/json"));
    }
}
