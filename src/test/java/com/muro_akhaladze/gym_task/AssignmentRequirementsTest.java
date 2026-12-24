package com.muro_akhaladze.gym_task;

import com.fasterxml.jackson.databind.JsonNode;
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

import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * One test per Assignment 1 requirement: REST/JSON CRUD, Spring Security (HTTP Basic against the
 * database, BCrypt, public vs protected endpoints, logout), centralized JSON error handling and Swagger.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class AssignmentRequirementsTest {

    @TempDir
    static Path uploadDir;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("app.upload-dir", () -> uploadDir.toString());
    }

    private static final String ADMIN = "Gym.Admin";
    private static final String PASSWORD = "password123";

    private final MockMvc mvc;
    private final ObjectMapper json;

    AssignmentRequirementsTest(MockMvc mvc, ObjectMapper json) {
        this.mvc = mvc;
        this.json = json;
    }

    /** Registers a fresh trainee and returns [username, password]. */
    private String[] newTrainee() throws Exception {
        String body = mvc.perform(post("/api/v1/trainees").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("firstName", "Req", "lastName",
                                "T" + UUID.randomUUID().toString().substring(0, 8),
                                "dateOfBirth", "2000-01-01", "address", "Street 1"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode node = json.readTree(body);
        return new String[]{node.get("username").asText(), node.get("password").asText()};
    }

    private String bearer(String username, String password) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", username, "password", password))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(body).get("token").asText();
    }

    // ---------- 1. REST / JSON / CRUD ----------

    @Test
    void trainingTypeFullCrud() throws Exception {
        String[] u = newTrainee();
        String name = "Pilates-" + UUID.randomUUID().toString().substring(0, 6);

        // public read, protected write
        mvc.perform(post("/api/v1/training-types").with(httpBasic(u[0], u[1]))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"X\"}"))
                .andExpect(status().isForbidden()); // a normal user is not an admin
        mvc.perform(get("/api/v1/training-types")).andExpect(status().isOk());
        mvc.perform(post("/api/v1/training-types").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"X\"}"))
                .andExpect(status().isUnauthorized());

        String created = mvc.perform(post("/api/v1/training-types").with(httpBasic(ADMIN, PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.name").value(name))
                .andReturn().getResponse().getContentAsString();
        int id = json.readTree(created).get("id").asInt();

        mvc.perform(get("/api/v1/training-types/" + id)).andExpect(status().isOk()).andExpect(jsonPath("$.name").value(name));
        mvc.perform(post("/api/v1/training-types").with(httpBasic(ADMIN, PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + name.toUpperCase() + "\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("DUPLICATE_TRAINING_TYPE"));
        mvc.perform(put("/api/v1/training-types/" + id).with(httpBasic(ADMIN, PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + name + "-2\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value(name + "-2"));
        mvc.perform(delete("/api/v1/training-types/" + id).with(httpBasic(ADMIN, PASSWORD))).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/training-types/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void trainingTypeInUseCannotBeDeleted() throws Exception {
        String[] u = newTrainee();
        String types = mvc.perform(get("/api/v1/training-types")).andReturn().getResponse().getContentAsString();
        // every seeded type is some trainer's specialization
        int usedId = json.readTree(types).get(0).get("id").asInt();
        mvc.perform(delete("/api/v1/training-types/" + usedId).with(httpBasic(ADMIN, PASSWORD)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("TRAINING_TYPE_IN_USE"));
    }

    @Test
    void myTrainingsListAndJsonOnlyResponses() throws Exception {
        mvc.perform(get("/api/v1/trainings").with(httpBasic("Liam.Anderson", "password123")))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.page.totalElements").value(3));
        // asking for XML is refused (JSON is the only format), with a JSON error
        mvc.perform(get("/api/v1/trainings").with(httpBasic("Liam.Anderson", "password123")).accept(MediaType.APPLICATION_XML))
                .andExpect(status().isNotAcceptable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    @Test
    void changePasswordAnswersJson() throws Exception {
        String[] u = newTrainee();
        mvc.perform(put("/api/v1/auth/change-password").with(httpBasic(u[0], u[1]))
                        .header("Accept-Language", "en")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + u[0] + "\",\"oldPassword\":\"" + u[1] + "\",\"newPassword\":\"newSecret123\"}"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.message").value("Password changed successfully"));
        // the new BCrypt hash is used for authentication from now on
        mvc.perform(get("/api/v1/auth/me").with(httpBasic(u[0], "newSecret123"))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/auth/me").with(httpBasic(u[0], u[1]))).andExpect(status().isUnauthorized());
    }

    // ---------- 2. Security ----------

    @Test
    void meEndpointIsProtected() throws Exception {
        mvc.perform(get("/api/v1/auth/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/me").with(httpBasic("Liam.Anderson", "password123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("Liam.Anderson"))
                .andExpect(jsonPath("$.profileType").value("TRAINEE"))
                .andExpect(jsonPath("$.roles[0]").value("ROLE_USER"));
    }

    @Test
    void writeOperationsNeedAuthentication() throws Exception {
        mvc.perform(put("/api/v1/trainees/Liam.Anderson").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/v1/trainings/1")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/trainings").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRevokesTokens() throws Exception {
        String[] u = newTrainee();
        String token = bearer(u[0], u[1]);
        mvc.perform(get("/api/v1/auth/me").header("Authorization", token)).andExpect(status().isOk());

        mvc.perform(post("/api/v1/auth/logout").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.message").exists());
        // the token no longer works; a fresh login does
        mvc.perform(get("/api/v1/auth/me").header("Authorization", token)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(u[0], u[1]))).andExpect(status().isOk());

        // logout needs valid credentials and is POST only
        mvc.perform(post("/api/v1/auth/logout")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/logout").with(httpBasic(u[0], "wrong"))).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/logout").with(httpBasic(u[0], u[1]))).andExpect(status().isOk());
    }

    @Test
    void passwordChangeRevokesOldTokens() throws Exception {
        String[] u = newTrainee();
        String token = bearer(u[0], u[1]);
        mvc.perform(put("/api/v1/auth/change-password").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + u[0] + "\",\"oldPassword\":\"" + u[1] + "\",\"newPassword\":\"another123\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", token)).andExpect(status().isUnauthorized());
    }

    @Test
    void h2ConsoleIsNotPublic() throws Exception {
        mvc.perform(get("/h2-console")).andExpect(status().isUnauthorized());
    }

    @Test
    void httpBasicHasBruteForceLockout() throws Exception {
        String[] u = newTrainee();
        for (int i = 0; i < 3; i++) {
            mvc.perform(get("/api/v1/auth/me").with(httpBasic(u[0], "wrong"))).andExpect(status().isUnauthorized());
        }
        // even the right password is refused now
        mvc.perform(get("/api/v1/auth/me").with(httpBasic(u[0], u[1])))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("TOO_MANY_ATTEMPTS"));
    }

    @Test
    void tokenOfDeletedUserGives401NotServerError() throws Exception {
        String[] u = newTrainee();
        String token = bearer(u[0], u[1]);
        mvc.perform(delete("/api/v1/trainees/" + u[0]).header("Authorization", token)).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
        mvc.perform(get("/api/v1/training-types").header("Authorization", token)).andExpect(status().isOk());
    }

    @Test
    void deactivatedUserCanLogInAndReactivate() throws Exception {
        String[] u = newTrainee();
        String path = "/api/v1/trainees/" + u[0];
        mvc.perform(patch(path).with(httpBasic(u[0], u[1])).contentType(MediaType.APPLICATION_JSON).content("{\"isActive\":false}"))
                .andExpect(status().isNoContent());
        mvc.perform(patch(path).with(httpBasic(u[0], u[1])).contentType(MediaType.APPLICATION_JSON).content("{\"isActive\":true}"))
                .andExpect(status().isNoContent());
        mvc.perform(get(path).with(httpBasic(u[0], u[1]))).andExpect(jsonPath("$.isActive").value(true));
    }

    @Test
    void adminOnlyEndpoints() throws Exception {
        String[] u = newTrainee();
        mvc.perform(get("/actuator/metrics").with(httpBasic(u[0], u[1]))).andExpect(status().isForbidden());
        mvc.perform(get("/actuator/metrics").with(httpBasic(ADMIN, PASSWORD))).andExpect(status().isOk());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.components").doesNotExist());
        mvc.perform(get("/api/v1/auth/me").with(httpBasic(ADMIN, PASSWORD)))
                .andExpect(jsonPath("$.profileType").value("ADMIN"))
                .andExpect(jsonPath("$.roles[1]").value("ROLE_ADMIN"));
    }

    @Test
    void publicReadsIncludeHeadAndYamlDocs() throws Exception {
        mvc.perform(head("/api/v1/training-types")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs.yaml")).andExpect(status().isOk());
    }

    @Test
    void corsPreflightNeedsNoCredentials() throws Exception {
        mvc.perform(options("/api/v1/trainings")
                        .header("Origin", "http://localhost:3000")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"));
    }

    @Test
    void pageSizeIsCappedAt100() throws Exception {
        mvc.perform(get("/api/v1/trainees/Liam.Anderson/trainings").param("size", "1000")
                        .with(httpBasic("Liam.Anderson", "password123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.size").value(100));
    }

    // ---------- 3. Centralized exception handling ----------

    @Test
    void unknownUsernameIs404WithStructuredBody() throws Exception {
        mvc.perform(get("/api/v1/trainees/Nobody.Here").with(httpBasic("Liam.Anderson", "password123")))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.path").value("/api/v1/trainees/Nobody.Here"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void errorsStayJsonWhateverTheAcceptHeader() throws Exception {
        // unknown URL requested by a browser -> still a 404 JSON error, not an HTML page
        mvc.perform(get("/api/v1/no-such-endpoint").with(httpBasic("Liam.Anderson", "password123")).accept(MediaType.TEXT_HTML))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(404));
        // client asks a JSON-only endpoint for HTML -> 406, as JSON
        mvc.perform(get("/api/v1/trainings/1").with(httpBasic("Liam.Anderson", "password123")).accept(MediaType.TEXT_HTML))
                .andExpect(status().isNotAcceptable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(406));
    }

    @Test
    void wrongJsonTypeNamesTheField() throws Exception {
        String[] u = newTrainee();
        mvc.perform(post("/api/v1/trainings").with(httpBasic(u[0], u[1])).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"traineeUsername\":\"" + u[0] + "\",\"trainerUsername\":\"Henry.Moore\","
                                + "\"trainingName\":\"X\",\"trainingDate\":\"not-a-date\",\"trainingDuration\":30}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.trainingDate").exists());
    }

    @Test
    void wrongMethodAndUnsupportedContentTypeAreJson() throws Exception {
        mvc.perform(patch("/api/v1/trainings/1").with(httpBasic("Liam.Anderson", "password123")))
                .andExpect(status().isMethodNotAllowed()).andExpect(jsonPath("$.status").value(405));
        mvc.perform(post("/api/v1/trainees").contentType(MediaType.TEXT_PLAIN).content("hi"))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.status").value(415));
        mvc.perform(post("/api/v1/trainees").contentType(MediaType.APPLICATION_JSON).content("{broken"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("INVALID_JSON"));
    }

    // ---------- 4. Swagger / OpenAPI ----------

    @Test
    void openApiDocumentsStatusCodesErrorsAndSecurity() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.ErrorResponse").exists())
                .andExpect(jsonPath("$.paths['/api/v1/trainees'].post.responses['201']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/trainings/{id}'].delete.responses['204']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/trainings/{id}'].get.responses['404']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/trainings/{id}'].get.responses['401']").exists())
                // documented errors match real behaviour
                .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.responses['401']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.responses['429']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/trainings'].post.responses['403']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/trainings'].post.responses['404']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/logout'].post.responses['409']").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/v1/trainees/{username}'].delete.responses['400']").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/v1/trainees/{username}'].put.responses['409']").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/v1/trainings'].post.responses['415']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/training-types/{id}'].put.responses['403']").exists())
                // logout (a security filter) is documented too
                .andExpect(jsonPath("$.paths['/api/v1/auth/logout'].post.responses['200']").exists())
                // no 403 where no ownership or role check exists
                .andExpect(jsonPath("$.paths['/api/v1/training-types/{id}'].get.responses['403']").doesNotExist())
                // photos are JSON too
                .andExpect(jsonPath("$.paths['/api/v1/users/{username}/photo'].post.requestBody.content['application/json']").exists())
                // public endpoints have no padlock
                .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.security").isEmpty())
                .andExpect(jsonPath("$.paths['/api/v1/trainings'].get.responses['200'].content['application/json']").exists());
    }
}
