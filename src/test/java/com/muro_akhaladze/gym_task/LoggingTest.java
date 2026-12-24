package com.muro_akhaladze.gym_task;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * The log files are written (main, separate error log, security audit log), carry the transaction id,
 * contain meaningful CRUD / security / exception entries, and never contain passwords or tokens.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class LoggingTest {

    @TempDir
    static Path uploadDir;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("app.upload-dir", () -> uploadDir.toString());
    }

    private static final Path LOG_DIR = Path.of(System.getProperty("logging.file.path", "logs"));

    private final MockMvc mvc;
    private final ObjectMapper json;

    LoggingTest(MockMvc mvc, ObjectMapper json) {
        this.mvc = mvc;
        this.json = json;
    }

    @Test
    void logFilesContainSafeCrudSecurityAndErrorEntries() throws Exception {
        String tx = "logtest-" + UUID.randomUUID().toString().substring(0, 8);
        String secret = "S3cret-" + UUID.randomUUID().toString().substring(0, 8);

        // register (CRUD), log in (security), use the token, fail a login, trigger 404 and 400 (exceptions)
        String reg = mvc.perform(post("/api/v1/trainees").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Log\",\"lastName\":\"T" + tx.substring(8) + "\",\"dateOfBirth\":\"2000-01-01\",\"address\":\"X 1\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String username = json.readTree(reg).get("username").asText();
        String password = json.readTree(reg).get("password").asText();

        String login = mvc.perform(post("/api/v1/auth/login").header("X-Transaction-Id", tx).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Transaction-Id", tx))
                .andReturn().getResponse().getContentAsString();
        String token = json.readTree(login).get("token").asText();

        mvc.perform(put("/api/v1/auth/change-password").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"oldPassword\":\"" + password + "\",\"newPassword\":\"" + secret + "\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"wrong-" + secret + "\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/trainings/424242").with(httpBasic(username, secret))).andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/trainees/" + username).with(httpBasic(username, secret))).andExpect(status().isNoContent());

        String main = read("gym-management.log");
        String errors = read("gym-management-error.log");
        String security = read("gym-management-security.log");

        // meaningful entries
        assertThat(main).contains("Registered trainee " + username).contains("Deleted trainee " + username)
                .contains("[tx=" + tx + "]").contains("Request completed: POST /api/v1/auth/login -> 200");
        assertThat(security).contains("event=LOGIN_SUCCESS user=" + username)
                .contains("event=PASSWORD_CHANGED user=" + username)
                .contains("event=LOGIN_FAILURE user=" + username);
        assertThat(main).contains("Client error 404 NOT_FOUND on GET /api/v1/trainings/424242 key=error.training.notFound");
        assertThat(security).contains("event=USER_REGISTERED user=" + username).contains("event=USER_DELETED user=" + username);
        // the separate error log: WARN and ERROR only (security warnings, server errors), no INFO lines
        assertThat(errors).contains("event=LOGIN_FAILURE user=" + username)
                .doesNotContain("Registered trainee " + username);
        assertThat(errors.lines()).noneMatch(line -> line.matches("^\\S+ \\S+ (INFO|DEBUG) .*"));

        // safe: no passwords, hashes or tokens anywhere
        for (String log : new String[]{main, errors, security}) {
            assertThat(log).doesNotContain(password).doesNotContain(secret).doesNotContain(token)
                    .doesNotContain("password123").doesNotContain("$2a$");
        }
    }

    @Test
    void clientValuesCannotForgeLogLines() throws Exception {
        // Unicode line separator in a name is rejected by validation
        mvc.perform(post("/api/v1/trainees").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"A\\u2028B\",\"lastName\":\"C\",\"dateOfBirth\":\"2000-01-01\",\"address\":\"X\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.firstName").exists());
        String marker = "FORGED" + UUID.randomUUID().toString().substring(0, 6);
        // a line break in a login username (audit log) and in a training type name (rejected by validation)
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"x\\n" + marker + " INFO fake\",\"password\":\"nope\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/training-types").with(httpBasic("Gym.Admin", "password123"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Yoga\\n" + marker + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.name").exists());
        for (String file : new String[]{"gym-management.log", "gym-management-security.log", "gym-management-error.log"}) {
            for (String line : read(file).split("\\R")) {
                assertThat(line).as(file).doesNotStartWith(marker);
            }
        }
    }

    @Test
    void rejectedTokensAreAuditedWithAReason() throws Exception {
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJMaWFtLkFuZGVyc29uIn0.forged"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
        assertThat(read("gym-management-security.log"))
                .contains("event=TOKEN_REJECTED user=- ip=127.0.0.1 path=/api/v1/auth/me reason=invalid_signature")
                .contains("reason=malformed")
                .doesNotContain(".forged"); // the token itself is never logged
    }

    private static String read(String file) throws Exception {
        Path path = LOG_DIR.resolve(file);
        assertThat(path).exists();
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
