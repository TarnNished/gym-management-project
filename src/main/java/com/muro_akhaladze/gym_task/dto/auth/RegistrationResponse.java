package com.muro_akhaladze.gym_task.dto.auth;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class RegistrationResponse {
    private String username;
    private String password;
    /** Localized status message, e.g. "Trainee Liam.Anderson registered". */
    private String message;

    public RegistrationResponse(String username, String password) {
        this.username = username;
        this.password = password;
    }
}
