package com.muro_akhaladze.gym_task.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

@Data
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "users")
public class User implements UserDetails {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private int userId;

    @Column(nullable = false, length = 50)
    @NotBlank(message = "First name cannot be blank")
    @Size(max = 50, message = "First name cannot exceed 50 characters")
    private String firstName;

    @Column(nullable = false, length = 50)
    @NotBlank(message = "Last name cannot be blank")
    @Size(max = 50, message = "Last name cannot exceed 50 characters")
    private String lastName;

    @Column(unique = true, nullable = false, length = 50)
    @NotBlank(message = "Username cannot be blank")
    @Size(max = 50, message = "Username cannot exceed 50 characters")
    private String userName;

    /** BCrypt hash, never the plain password. */
    @ToString.Exclude
    @JsonIgnore
    @Column(nullable = false)
    @NotBlank(message = "Password cannot be blank")
    private String password;

    @Column(nullable = false)
    private boolean isActive = true;

    /** Admins may manage training types and read actuator metrics; everyone else is ROLE_USER only. */
    @JsonIgnore
    @Column(nullable = false)
    private boolean admin = false;

    /** JWTs issued before this moment (epoch millis) are rejected: set on logout and password change. */
    @JsonIgnore
    @Column
    private Long tokensRevokedAt;

    /** Stored file name of the uploaded profile photo (inside the upload directory). */
    @Column(length = 255)
    private String photoPath;

    @Override
    @JsonIgnore
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return admin
                ? List.of(new SimpleGrantedAuthority("ROLE_USER"), new SimpleGrantedAuthority("ROLE_ADMIN"))
                : List.of(new SimpleGrantedAuthority("ROLE_USER"));
    }

    @Override
    public String getUsername() {
        return this.userName;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    /**
     * Always true: "isActive" is a gym profile status (inactive trainers are hidden from lists and
     * cannot get new trainings), not a login ban. Otherwise a user who deactivated their profile
     * could never log in again to reactivate it via PATCH.
     */
    @Override
    public boolean isEnabled() {
        return true;
    }
}
