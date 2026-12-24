package com.muro_akhaladze.gym_task.dto.user;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class PhotoUploadResponse {
    private String username;
    private String storedFileName;
    private String originalFileName;
    private String contentType;
    private long size;
    private String downloadUrl;
    /** Localized status message, e.g. "Photo uploaded". */
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private String message;

    public PhotoUploadResponse(String username, String storedFileName, String originalFileName, String contentType,
                               long size, String downloadUrl) {
        this(username, storedFileName, originalFileName, contentType, size, downloadUrl, null);
    }
}
