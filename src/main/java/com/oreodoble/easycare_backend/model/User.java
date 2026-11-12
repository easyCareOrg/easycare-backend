package com.oreodoble.easycare_backend.model;

import com.oreodoble.easycare_backend.model.enums.Role;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(
    sql =
        "UPDATE users SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id=?")
@SQLRestriction("deleted_at IS NULL")
public class User extends BaseEntity {

  @Column(name = "first_name", nullable = false)
  private String firstName;

  @Column(name = "last_name", nullable = false)
  private String lastName;

  @Column(nullable = false, unique = true)
  private String email;

  /** Teléfono de contacto (ficha de emergencia). Opcional. */
  private String phone;

  /** Null for Google-only accounts that never set a password. */
  @Column(name = "password_hash")
  private String passwordHash;

  /**
   * Legacy account-level role. Null for new users created via Google until onboarding assigns
   * membership roles.
   */
  @Enumerated(EnumType.STRING)
  private Role role;

  /** Google ID token subject; unique when present. */
  @Column(name = "google_sub", unique = true)
  private String googleSub;

  /**
   * False for newly created Google users until they finish the first onboarding step. DB default
   * true keeps existing rows onboarded when the column is added via ddl-auto.
   */
  @Builder.Default
  @Column(
      name = "onboarding_complete",
      nullable = false,
      columnDefinition = "boolean not null default true")
  private boolean onboardingComplete = false;
}
