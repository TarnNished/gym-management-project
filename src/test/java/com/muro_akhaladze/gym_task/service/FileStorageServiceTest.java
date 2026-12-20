package com.muro_akhaladze.gym_task.service;

import com.muro_akhaladze.gym_task.exceptions.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileStorageServiceTest {

    @TempDir
    Path dir;

    @Test
    void storesImageUnderGeneratedName() throws Exception {
        FileStorageService storage = new FileStorageService(dir.toString());
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3};
        String name = storage.store(png, "image/png", "me.png");

        assertThat(name).endsWith(".png").doesNotContain("me");
        assertThat(Files.readAllBytes(dir.resolve(name))).isEqualTo(png);
        assertThat(storage.read(name)).isEqualTo(png);
        assertThat(storage.contentTypeOf(name)).isEqualTo("image/png");

        storage.delete(name);
        assertThat(Files.exists(dir.resolve(name))).isFalse();
    }

    @Test
    void rejectsEmptyAndNonImageFiles() {
        FileStorageService storage = new FileStorageService(dir.toString());
        assertThatThrownBy(() -> storage.store(new byte[0], "image/png", "x.png"))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> storage.store(new byte[]{1}, "application/octet-stream", "x.exe"))
                .isInstanceOf(ApiException.class);
        // right Content-Type, wrong bytes
        assertThatThrownBy(() -> storage.store("text".getBytes(), "image/jpeg", "x.jpg"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void rejectsPathTraversal() {
        FileStorageService storage = new FileStorageService(dir.toString());
        assertThatThrownBy(() -> storage.read("../../etc/passwd")).isInstanceOf(ApiException.class);
    }
}
