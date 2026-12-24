package com.muro_akhaladze.gym_task.config;

import com.muro_akhaladze.gym_task.dto.common.MessageResponse;
import com.muro_akhaladze.gym_task.dto.error.ErrorResponse;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger UI / OpenAPI setup.
 * <ul>
 *   <li>The "Authorize" button accepts HTTP Basic credentials or a JWT from POST /api/v1/auth/login;
 *       they are then sent with every "Try it out" request. Public endpoints are marked with
 *       {@code @SecurityRequirements} (no padlock).</li>
 *   <li>Every operation documents the JSON {@link ErrorResponse} for the errors it can return.</li>
 * </ul>
 */
@Configuration
public class OpenApiConfig {

    private static final String BASIC = "basicAuth";
    private static final String BEARER = "bearerAuth";
    private static final String ERROR_REF = "#/components/schemas/ErrorResponse";

    @Bean
    public OpenAPI gymOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Gym Management API")
                        .version("1.0")
                        .description("Secure REST API for a gym (trainees, trainers, trainings, training types). "
                                + "JSON in, JSON out for every endpoint (profile photos travel as base64 inside JSON).\n\n"
                                + "To call protected endpoints click **Authorize** and either "
                                + "(1) fill in **basicAuth** with a username and password (demo user Liam.Anderson / password123; admin Gym.Admin / password123 for training-type changes), or "
                                + "(2) log in with POST /api/v1/auth/login, copy the token and paste it into **bearerAuth**.\n\n"
                                + "**Languages:** messages and errors are in Georgian (ka) by default; send "
                                + "`Accept-Language: en` (or `?lang=en`) for English.\n\n"
                                + "All errors share one JSON shape: ErrorResponse."))
                .components(new Components()
                        .addSecuritySchemes(BASIC, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("basic")
                                .description("Username and password stored in the database"))
                        .addSecuritySchemes(BEARER, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Token from POST /api/v1/auth/login")))
                // either scheme is enough
                .addSecurityItem(new SecurityRequirement().addList(BASIC))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }

    /** Adds the ErrorResponse schema and the error responses each operation can produce. */
    @Bean
    public OpenApiCustomizer errorResponsesCustomizer() {
        return openApi -> {
            ModelConverters.getInstance().readAll(ErrorResponse.class)
                    .forEach((name, schema) -> openApi.getComponents().addSchemas(name, schema));
            ModelConverters.getInstance().readAll(MessageResponse.class)
                    .forEach((name, schema) -> openApi.getComponents().addSchemas(name, schema));
            if (openApi.getPaths() == null) {
                return;
            }
            addLogout(openApi);
            openApi.getPaths().forEach((path, item) -> item.readOperationsMap().forEach((method, op) -> {
                ApiResponses responses = op.getResponses();
                boolean isPublic = op.getSecurity() != null && op.getSecurity().isEmpty();
                if (canBeBadRequest(op)) {
                    addIfMissing(responses, "400", "Invalid input: validation failed, malformed JSON or bad parameter");
                }
                if (!isPublic) {
                    addIfMissing(responses, "401", "Not authenticated (missing or wrong credentials)");
                    if (canBeForbidden(path, method)) {
                        addIfMissing(responses, "403", "Authenticated, but not allowed to access this resource");
                    }
                }
                if (path.contains("{")) {
                    addIfMissing(responses, "404", "Resource with this id/username does not exist");
                }
                if (canConflict(path, method)) {
                    addIfMissing(responses, "409", "Conflicts with existing data (duplicate, in use, inactive user)");
                }
                if (!isPublic) {
                    addIfMissing(responses, "429", "Too many failed HTTP Basic logins for this username from your IP (5 minutes)");
                }
                addEndpointSpecificErrors(path, method, responses);
                if (op.getRequestBody() != null) {
                    addIfMissing(responses, "415", "Content-Type is not application/json");
                }
                addIfMissing(responses, "406", "Accept header does not allow application/json");
                op.addParametersItem(new io.swagger.v3.oas.models.parameters.HeaderParameter()
                        .name("Accept-Language")
                        .required(false)
                        .description("Language of messages and errors: ka (Georgian, default), en (English) or de (German). "
                                + "Alternatively add ?lang=en to the URL.")
                        .schema(new io.swagger.v3.oas.models.media.StringSchema()
                                ._enum(java.util.List.of("ka", "en", "de"))._default("ka")));
            }));
        };
    }

    /** 400 only where there is something to validate: a body, query parameters or a numeric path id. */
    private static boolean canBeBadRequest(io.swagger.v3.oas.models.Operation op) {
        if (op.getRequestBody() != null) {
            return true;
        }
        return op.getParameters() != null && op.getParameters().stream().anyMatch(p ->
                "query".equals(p.getIn())
                        || ("path".equals(p.getIn()) && p.getSchema() != null && "integer".equals(p.getSchema().getType())));
    }

    /** 409 exactly where the services throw CONFLICT: inactive participant, duplicate or in-use training type. */
    private static boolean canConflict(String path, PathItem.HttpMethod method) {
        if (path.equals("/api/v1/trainings")) {
            return method == PathItem.HttpMethod.POST;
        }
        return path.startsWith("/api/v1/training-types") && method != PathItem.HttpMethod.GET;
    }

    /** Errors that the path heuristics cannot guess. */
    private static void addEndpointSpecificErrors(String path, PathItem.HttpMethod method, ApiResponses responses) {
        if (method != PathItem.HttpMethod.POST && method != PathItem.HttpMethod.PUT) {
            return;
        }
        switch (path) {
            case "/api/v1/auth/login" -> {
                addIfMissing(responses, "401", "Wrong username or password (INVALID_CREDENTIALS)");
                addIfMissing(responses, "429", "3 failed logins for this username from your IP: blocked for 5 minutes");
            }
            case "/api/v1/trainings" -> {
                addIfMissing(responses, "403", "You are neither the trainee nor the trainer of this training");
                addIfMissing(responses, "404", "Trainee or trainer does not exist");
            }
            case "/api/v1/trainers" -> addIfMissing(responses, "404", "Specialization (training type) does not exist");
            case "/api/v1/auth/change-password" -> addIfMissing(responses, "404", "User does not exist");
            default -> { }
        }
    }

    /** 403 only where an ownership or role check exists (profiles, trainings, own photo, password, admin-only). */
    private static boolean canBeForbidden(String path, PathItem.HttpMethod method) {
        if (path.startsWith("/api/v1/training-types")) {
            return method != PathItem.HttpMethod.GET; // changes need ROLE_ADMIN
        }
        if (path.endsWith("/photo") && method == PathItem.HttpMethod.GET) {
            return false; // any logged-in user may view a photo
        }
        return path.contains("{") || path.endsWith("/change-password");
    }

    /** Logout is handled by a Spring Security filter, not a controller, so it is added to the spec here. */
    private static void addLogout(OpenAPI openApi) {
        openApi.getPaths().addPathItem("/api/v1/auth/logout", new PathItem().post(new Operation()
                .addTagsItem("Authentication")
                .operationId("logout")
                .summary("Logout: revoke all your JWTs")
                .description("Stateless API: there is no session to end. Logging out revokes every token issued to you "
                        + "so far (log in again for a new one). Send your Basic credentials or Bearer token.")
                .responses(new ApiResponses().addApiResponse("200", new ApiResponse()
                        .description("Logged out")
                        .content(new Content().addMediaType(org.springframework.http.MediaType.APPLICATION_JSON_VALUE,
                                new MediaType().schema(new Schema<MessageResponse>().$ref("#/components/schemas/MessageResponse"))))))));
    }

    private static void addIfMissing(ApiResponses responses, String code, String description) {
        if (!responses.containsKey(code)) {
            responses.addApiResponse(code, new ApiResponse()
                    .description(description)
                    .content(new Content().addMediaType(org.springframework.http.MediaType.APPLICATION_JSON_VALUE,
                            new MediaType().schema(new Schema<ErrorResponse>().$ref(ERROR_REF)))));
        }
    }
}
