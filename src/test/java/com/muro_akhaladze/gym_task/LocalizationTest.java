package com.muro_akhaladze.gym_task;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.web.servlet.MockMvc;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** i18n: Georgian is the primary/default language, English on request, Georgian fallback for anything else. */
@SpringBootTest
@AutoConfigureMockMvc
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class LocalizationTest {

    @TempDir
    static Path uploadDir;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("app.upload-dir", () -> uploadDir.toString());
    }

    private static final String USER = "Liam.Anderson";
    private static final String PASSWORD = "password123";

    private final MockMvc mvc;

    LocalizationTest(MockMvc mvc) {
        this.mvc = mvc;
    }

    @Test
    void errorsAreGeorgianByDefault() throws Exception {
        mvc.perform(get("/api/v1/trainings/99999").with(httpBasic(USER, PASSWORD)))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Content-Language", "ka"))
                .andExpect(jsonPath("$.error").value("NOT_FOUND")) // machine-readable code stays the same
                .andExpect(jsonPath("$.message").value("ვარჯიში 99999 ვერ მოიძებნა"));
    }

    @Test
    void englishViaAcceptLanguageHeader() throws Exception {
        mvc.perform(get("/api/v1/trainings/99999").with(httpBasic(USER, PASSWORD)).header("Accept-Language", "en-US,en;q=0.9"))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Content-Language", "en"))
                .andExpect(jsonPath("$.message").value("Training 99999 not found"));
    }

    @Test
    void langParameterWinsOverHeader() throws Exception {
        mvc.perform(get("/api/v1/trainings/99999").param("lang", "en").with(httpBasic(USER, PASSWORD)).header("Accept-Language", "ka"))
                .andExpect(jsonPath("$.message").value("Training 99999 not found"));
    }

    @Test
    void unsupportedLanguageFallsBackToGeorgian() throws Exception {
        mvc.perform(get("/api/v1/trainings/99999").with(httpBasic(USER, PASSWORD)).header("Accept-Language", "fr-FR"))
                .andExpect(header().string("Content-Language", "ka"))
                .andExpect(jsonPath("$.message").value("ვარჯიში 99999 ვერ მოიძებნა"));
    }

    @Test
    void validationMessagesAreLocalized() throws Exception {
        mvc.perform(post("/api/v1/trainees").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("შეყვანილი მონაცემები არასწორია"))
                .andExpect(jsonPath("$.fieldErrors.firstName").value("სახელი სავალდებულოა"))
                .andExpect(jsonPath("$.fieldErrors.dateOfBirth").value("დაბადების თარიღი სავალდებულოა"));

        mvc.perform(post("/api/v1/trainees").header("Accept-Language", "en").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(jsonPath("$.message").value("Input validation failed"))
                .andExpect(jsonPath("$.fieldErrors.firstName").value("First name is required"))
                .andExpect(jsonPath("$.fieldErrors.dateOfBirth").value("Date of birth is required"));
    }

    @Test
    void securityErrorsFromFiltersAreLocalized() throws Exception {
        mvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Content-Language", "ka"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("საჭიროა ავთენტიფიკაცია")));
        mvc.perform(get("/api/v1/auth/me").header("Accept-Language", "en"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("Authentication required")));
        // 403 from the role check
        mvc.perform(post("/api/v1/training-types").with(httpBasic(USER, PASSWORD)).header("Accept-Language", "en")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"X\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Access denied"));
    }

    @Test
    void statusMessagesAreLocalized() throws Exception {
        String body = "{\"username\":\"" + USER + "\",\"password\":\"" + PASSWORD + "\"}";
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("შესვლა წარმატებით შესრულდა"));
        mvc.perform(post("/api/v1/auth/login").header("Accept-Language", "en").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(jsonPath("$.message").value("Login successful"));
    }

    @Test
    void bundlesHaveTheSameKeysAndGeorgianIsTheFallback() throws Exception {
        Properties base = load("messages.properties");
        Properties ka = load("messages_ka.properties");
        Properties en = load("messages_en.properties");
        Properties de = load("messages_de.properties");
        assertThat(ka.stringPropertyNames()).isNotEmpty()
                .isEqualTo(en.stringPropertyNames()).isEqualTo(de.stringPropertyNames()).isEqualTo(base.stringPropertyNames());
        assertThat(base).isEqualTo(ka); // the fallback is the primary language, entry for entry
        assertThat(ka.getProperty("error.training.notFound")).contains("ვარჯიში"); // really Georgian, read as UTF-8
    }

    @Test
    void germanIsSupportedToo() throws Exception {
        mvc.perform(get("/api/v1/trainings/99999").with(httpBasic(USER, PASSWORD)).header("Accept-Language", "de-DE"))
                .andExpect(header().string("Content-Language", "de"))
                .andExpect(jsonPath("$.message").value("Training 99999 wurde nicht gefunden"));
    }

    @Test
    void malformedAcceptLanguageFallsBackToGeorgian() throws Exception {
        for (String header : new String[]{",", "en;q=abc", "*"}) {
            mvc.perform(get("/api/v1/trainings/99999").with(httpBasic(USER, PASSWORD)).header("Accept-Language", header))
                    .andExpect(header().string("Content-Language", "ka"))
                    .andExpect(jsonPath("$.message").value("ვარჯიში 99999 ვერ მოიძებნა"));
        }
    }

    @Test
    void contentLanguageIsOnEveryResponse() throws Exception {
        mvc.perform(patch("/api/v1/trainings/1").with(httpBasic(USER, PASSWORD)).header("Accept-Language", "en"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Content-Language", "en"))
                .andExpect(jsonPath("$.message").value("HTTP method PATCH is not allowed for this endpoint"));
        mvc.perform(post("/api/v1/auth/logout").with(httpBasic(USER, PASSWORD)).header("Accept-Language", "en"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Language", "en"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("User Liam.Anderson logged out")));
    }

    @Test
    void constraintsWithoutOwnKeyAreStillLocalized() throws Exception {
        mvc.perform(patch("/api/v1/trainees/" + USER).with(httpBasic(USER, PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.isActive").value("აქტიურობის სტატუსი (isActive) სავალდებულოა"));
    }

    @Test
    void registrationStatusMessageIsLocalized() throws Exception {
        String body = "{\"firstName\":\"Nino\",\"lastName\":\"Beridze\",\"dateOfBirth\":\"1999-05-05\",\"address\":\"Tbilisi 1\"}";
        mvc.perform(post("/api/v1/trainees").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.endsWith("წარმატებით დარეგისტრირდა")));
    }

    /** Every Bean Validation constraint in the DTOs and entities must use a message key, never literal text. */
    @Test
    void everyConstraintUsesAMessageKey() throws Exception {
        var scanner = new org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter((reader, factory) -> true);
        java.util.List<String> offenders = new java.util.ArrayList<>();
        for (String pkg : new String[]{"com.muro_akhaladze.gym_task.dto", "com.muro_akhaladze.gym_task.entity"}) {
            for (var candidate : scanner.findCandidateComponents(pkg)) {
                Class<?> type = Class.forName(candidate.getBeanClassName());
                java.util.List<java.lang.reflect.AnnotatedElement> members = new java.util.ArrayList<>(java.util.List.of(type.getDeclaredFields()));
                members.addAll(java.util.List.of(type.getDeclaredMethods()));
                for (var member : members) {
                    for (var annotation : member.getAnnotations()) {
                        if (annotation.annotationType().isAnnotationPresent(jakarta.validation.Constraint.class)) {
                            String message = (String) annotation.annotationType().getMethod("message").invoke(annotation);
                            if (!message.matches("\\{[a-zA-Z0-9.]+\\}") || message.startsWith("{jakarta.")) {
                                offenders.add(type.getSimpleName() + "." + member + " " + annotation.annotationType().getSimpleName());
                            }
                        }
                    }
                }
            }
        }
        assertThat(offenders).isEmpty();
    }

    private static Properties load(String name) throws Exception {
        Properties p = new Properties();
        try (var reader = new InputStreamReader(new ClassPathResource(name).getInputStream(), StandardCharsets.UTF_8)) {
            p.load(reader);
        }
        return p;
    }
}
