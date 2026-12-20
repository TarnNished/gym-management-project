package com.muro_akhaladze.gym_task.dto.user;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Body of POST /api/v1/users/{username}/photo: the image travels as base64 inside JSON. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PhotoUploadRequest {
    @NotBlank(message = "File name is required")
    @Size(max = 255, message = "File name cannot exceed 255 characters")
    @Schema(example = "me.png")
    private String fileName;

    @NotBlank(message = "Content type is required")
    @Pattern(regexp = "image/(jpeg|png|webp|gif)", message = "Content type must be image/jpeg, image/png, image/webp or image/gif")
    @Schema(example = "image/png")
    private String contentType;

    @NotBlank(message = "contentBase64 is required")
    @Schema(description = "The image bytes, base64-encoded (max 5 MB decoded). A 'data:image/png;base64,' prefix is allowed.",
            example = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==")
    private String contentBase64;
}
