package com.oreodoble.easycare_backend.model;

import com.oreodoble.easycare_backend.model.enums.MembershipStatus;
import com.oreodoble.easycare_backend.model.enums.Role;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

@Entity
@Table(
    name = "care_memberships",
    uniqueConstraints = {
      @UniqueConstraint(
          name = "uk_care_memberships_elderly_user",
          columnNames = {"elderly_id", "user_id"})
    })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(
    sql =
        "UPDATE care_memberships SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id=?")
@SQLRestriction("deleted_at IS NULL")
public class CareMembership extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "elderly_id", nullable = false)
  @OnDelete(action = OnDeleteAction.CASCADE)
  private Elderly elderly;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "user_id", nullable = false)
  @OnDelete(action = OnDeleteAction.CASCADE)
  private User user;

  /**
   * Serialización JSON canónica compatible con WatermelonDB, ej: '["FAMILY_COORDINATOR"]' o
   * '["CAREGIVER","FAMILY_COORDINATOR"]'.
   */
  @Column(name = "roles", nullable = false)
  private String roles;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private MembershipStatus status;

  public Set<Role> getParsedRoles() {
    return parseRoles(this.roles);
  }

  public boolean hasRole(Role role) {
    return getParsedRoles().contains(role);
  }

  public static String serializeRoles(Role... roles) {
    return serializeRoles(Arrays.asList(roles));
  }

  public static String serializeRoles(Collection<Role> roles) {
    return roles.stream()
        .distinct()
        .sorted((a, b) -> a.name().compareTo(b.name()))
        .map(r -> "\"" + r.name() + "\"")
        .collect(Collectors.joining(",", "[", "]"));
  }

  public static Set<Role> parseRoles(String raw) {
    if (raw == null || raw.isBlank()) {
      return EnumSet.noneOf(Role.class);
    }
    Set<Role> result = EnumSet.noneOf(Role.class);
    for (Role candidate : Role.values()) {
      if (raw.contains("\"" + candidate.name() + "\"") || raw.contains(candidate.name())) {
        result.add(candidate);
      }
    }
    return result;
  }

  public static String mergeRolesJson(String existingJson, Role... additionalRoles) {
    Set<Role> merged = parseRoles(existingJson);
    merged.addAll(Arrays.asList(additionalRoles));
    return serializeRoles(merged);
  }
}
