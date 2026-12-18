package com.example.app.security.model.entity;

import com.example.app.common.model.entity.BaseEntity;
import com.example.app.security.constant.RoleType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Collections;
import java.util.Set;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

@Data
@Builder
@EqualsAndHashCode(callSuper = true)
@Document(collection = "identities")
public class IdentityEntity extends BaseEntity {

    @Id private String id;

    @Version private Long version;

    @Email(message = "Invalid email format")
    @NotBlank(message = "Email cannot be blank")
    private String email;

    @NotBlank(message = "Username cannot be blank")
    @Size(min = 3, max = 64, message = "Username must be between 3 and 64 characters")
    private String userName;

    @ToString.Exclude
    @NotBlank(message = "Password cannot be blank")
    private String password;

    private RoleType role;
    private Boolean isActive;
    private Long tokenVersion;
    private Set<String> identifiers;

    public Set<String> getIdentifiers() {
        return identifiers == null ? Set.of() : Collections.unmodifiableSet(identifiers);
    }

    public long currentTokenVersion() {
        return tokenVersion == null ? 0L : tokenVersion;
    }
}
