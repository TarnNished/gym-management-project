package com.muro_akhaladze.gym_task.service;

import com.muro_akhaladze.gym_task.exceptions.ApiException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

/** Saves uploaded images physically on the local disk (directory set by {@code app.upload-dir}). */
@Service
@Slf4j
public class FileStorageService {

    /** Largest accepted image (decoded bytes). */
    public static final int MAX_BYTES = 5 * 1024 * 1024;

    private static final Map<String, String> ALLOWED_TYPES = Map.of(
            "image/jpeg", ".jpg",
            "image/png", ".png",
            "image/webp", ".webp",
            "image/gif", ".gif");

    private final Path uploadDir;

    public FileStorageService(@Value("${app.upload-dir:uploads}") String uploadDir) {
        this.uploadDir = Path.of(uploadDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.uploadDir);
        } catch (IOException e) {
            throw new IllegalStateException("Could not create upload directory " + this.uploadDir, e);
        }
        log.info("Uploaded files are stored in {}", this.uploadDir);
    }

    /** Validates and saves the image; returns the generated file name that is stored in the DB. */
    public String store(byte[] content, String contentType, String originalFileName) {
        if (content == null || content.length == 0) {
            throw new ApiException("EMPTY_FILE", HttpStatus.BAD_REQUEST, "error.file.empty");
        }
        if (content.length > MAX_BYTES) {
            throw new ApiException("FILE_TOO_LARGE", HttpStatus.PAYLOAD_TOO_LARGE, "error.file.tooLarge", 5);
        }
        String extension = ALLOWED_TYPES.get(contentType);
        if (extension == null) {
            throw new ApiException("UNSUPPORTED_FILE_TYPE", HttpStatus.UNSUPPORTED_MEDIA_TYPE, "error.file.unsupportedType");
        }
        if (!hasImageSignature(content, contentType)) {
            throw new ApiException("INVALID_FILE_CONTENT", HttpStatus.UNSUPPORTED_MEDIA_TYPE, "error.file.invalidContent", contentType);
        }
        String storedName = UUID.randomUUID() + extension;
        Path target = uploadDir.resolve(storedName);
        try {
            Files.write(target, content);
        } catch (IOException e) {
            throw ApiException.serverError("STORAGE_ERROR", "error.file.storeFailed", e);
        }
        log.info("Stored upload '{}' as {}", StringUtils.cleanPath(String.valueOf(originalFileName)), storedName); // no absolute server paths in logs
        return storedName;
    }

    /** Checks the first bytes ("magic numbers") so a renamed text/exe file is not accepted as an image. */
    private static boolean hasImageSignature(byte[] h, String contentType) {
        int n = h.length;
        return switch (contentType) {
            case "image/jpeg" -> n >= 3 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF;
            case "image/png" -> n >= 8 && (h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G'
                    && h[4] == 0x0D && h[5] == 0x0A && h[6] == 0x1A && h[7] == 0x0A;
            case "image/gif" -> n >= 4 && h[0] == 'G' && h[1] == 'I' && h[2] == 'F' && h[3] == '8';
            case "image/webp" -> n >= 12 && h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F'
                    && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P';
            default -> false;
        };
    }

    /** Reads a stored file. */
    public byte[] read(String storedName) {
        try {
            return Files.readAllBytes(resolveSafe(storedName));
        } catch (NoSuchFileException e) {
            throw new ApiException("NOT_FOUND", HttpStatus.NOT_FOUND, "error.file.notFound");
        } catch (IOException e) {
            throw ApiException.serverError("STORAGE_ERROR", "error.file.readFailed", e);
        }
    }

    /** MIME type of a stored file, from the extension we gave it. */
    public String contentTypeOf(String storedName) {
        return ALLOWED_TYPES.entrySet().stream()
                .filter(e -> storedName.endsWith(e.getValue()))
                .map(Map.Entry::getKey)
                .findFirst().orElse("application/octet-stream");
    }

    public void delete(String storedName) {
        try {
            Files.deleteIfExists(resolveSafe(storedName));
        } catch (IOException e) {
            log.warn("Could not delete file {}: {}", storedName, e.getMessage());
        }
    }

    private Path resolveSafe(String storedName) {
        Path path = uploadDir.resolve(storedName).normalize();
        if (!path.startsWith(uploadDir)) {
            throw new ApiException("INVALID_PATH", HttpStatus.BAD_REQUEST, "error.file.invalidPath");
        }
        return path;
    }
}
