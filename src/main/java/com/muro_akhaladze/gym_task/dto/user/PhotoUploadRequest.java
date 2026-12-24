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
    @NotBlank(message = "{validation.fileName.required}")
    @Size(max = 255, message = "{validation.fileName.size}")
    @Schema(example = "me.png")
    @Pattern(regexp = "[^\\p{Cc}\\p{Zl}\\p{Zp}]*", message = "{validation.noControlChars}")
    private String fileName;

    @NotBlank(message = "{validation.contentType.required}")
    @Pattern(regexp = "image/(jpeg|png|webp|gif)", message = "{validation.contentType.pattern}")
    @Schema(example = "image/png")
    private String contentType;

    @NotBlank(message = "{validation.contentBase64.required}")
    @Schema(description = "The image bytes, base64-encoded (max 5 MB decoded). A 'data:image/png;base64,' prefix is allowed.",
            example = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==")
    private String contentBase64;
}
