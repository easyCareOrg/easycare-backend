package com.oreodoble.easycare_backend.service;

import com.oreodoble.easycare_backend.model.CareMembership;
import com.oreodoble.easycare_backend.model.CaregiverAssignment;
import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.enums.AssignmentStatus;
import com.oreodoble.easycare_backend.model.enums.MembershipStatus;
import com.oreodoble.easycare_backend.model.enums.Role;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CareMembershipService {

  private final NamedParameterJdbcTemplate jdbc;

  private record ExistingMembershipRow(UUID id, String roles, String status, Timestamp deletedAt) {}

  private ExistingMembershipRow findExistingByJdbc(UUID elderlyId, UUID userId) {
    List<ExistingMembershipRow> rows =
        jdbc.query(
            """
            SELECT id, roles, status, deleted_at
            FROM care_memberships
            WHERE elderly_id = :elderlyId AND user_id = :userId
            LIMIT 1
            """,
            new MapSqlParameterSource().addValue("elderlyId", elderlyId).addValue("userId", userId),
            (rs, rowNum) ->
                new ExistingMembershipRow(
                    rs.getObject("id", UUID.class),
                    rs.getString("roles"),
                    rs.getString("status"),
                    rs.getTimestamp("deleted_at")));
    return rows.isEmpty() ? null : rows.getFirst();
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void upsertMembership(
      UUID elderlyId, UUID userId, Collection<Role> rolesToAssign, MembershipStatus status) {
    upsertMembershipInternal(elderlyId, userId, status, rolesToAssign);
  }

  /**
   * Crea o actualiza (reactivando si tenía deleted_at != null) la membresía de un usuario sobre un
   * adulto mayor, evitando DataIntegrityViolationException por uk_care_memberships_elderly_user
   * + @SQLRestriction.
   */
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void upsertMembership(
      UUID elderlyId, UUID userId, MembershipStatus status, Collection<Role> rolesToAssign) {
    upsertMembershipInternal(elderlyId, userId, status, rolesToAssign);
  }

  /**
   * Same as {@link #upsertMembership(UUID, UUID, MembershipStatus, Collection)} but joins the
   * caller's transaction so invitation exclusivity locks remain effective.
   */
  @Transactional(propagation = Propagation.REQUIRED)
  public void upsertMembershipInCurrentTransaction(
      UUID elderlyId, UUID userId, MembershipStatus status, Collection<Role> rolesToAssign) {
    upsertMembershipInternal(elderlyId, userId, status, rolesToAssign);
  }

  private void upsertMembershipInternal(
      UUID elderlyId, UUID userId, MembershipStatus status, Collection<Role> rolesToAssign) {
    if (elderlyId == null || userId == null || rolesToAssign == null || rolesToAssign.isEmpty()) {
      return;
    }

    Set<Role> requested = EnumSet.copyOf(rolesToAssign);
    boolean elderlyRole = requested.contains(Role.ELDERLY);
    if (elderlyRole && requested.size() != 1) {
      throw new org.springframework.web.server.ResponseStatusException(
          org.springframework.http.HttpStatus.BAD_REQUEST,
          "El rol ELDERLY no se puede combinar con roles operativos");
    }

    ExistingMembershipRow existing = findExistingByJdbc(elderlyId, userId);

    Set<Role> finalRoles = EnumSet.copyOf(rolesToAssign);
    MembershipStatus finalStatus = status != null ? status : MembershipStatus.ACTIVE;
    UUID membershipId = UUID.randomUUID();

    if (existing != null) {
      membershipId = existing.id();
      if (existing.deletedAt() == null) {
        Set<Role> existingRoles = CareMembership.parseRoles(existing.roles());
        if (elderlyRole || existingRoles.contains(Role.ELDERLY)) {
          // ELDERLY is exclusive: never merge with coordinator/caregiver roles.
          finalRoles = EnumSet.of(Role.ELDERLY);
        } else {
          finalRoles.addAll(existingRoles);
          if ("ACTIVE".equals(existing.status())
              && existingRoles.contains(Role.FAMILY_COORDINATOR)) {
            finalStatus = MembershipStatus.ACTIVE;
          }
        }
      } else if (elderlyRole) {
        finalRoles = EnumSet.of(Role.ELDERLY);
      }
    }

    String serializedRoles = CareMembership.serializeRoles(finalRoles);
    var params =
        new MapSqlParameterSource()
            .addValue("id", membershipId)
            .addValue("elderlyId", elderlyId)
            .addValue("userId", userId)
            .addValue("roles", serializedRoles)
            .addValue("status", finalStatus.name());

    jdbc.update(
        """
        INSERT INTO care_memberships (id, elderly_id, user_id, roles, status, created_at, updated_at, deleted_at)
        VALUES (:id, :elderlyId, :userId, :roles, :status, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, NULL)
        ON CONFLICT (elderly_id, user_id) DO UPDATE
          SET roles = EXCLUDED.roles,
              status = EXCLUDED.status,
              deleted_at = NULL,
              updated_at = CURRENT_TIMESTAMP
        """,
        params);
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void syncFromElderly(Elderly elderly) {
    if (elderly == null
        || elderly.getId() == null
        || elderly.getFamilyCoordinator() == null
        || elderly.getFamilyCoordinator().getId() == null) {
      return;
    }
    UUID elderlyId = elderly.getId();
    UUID coordinatorId = elderly.getFamilyCoordinator().getId();

    if (elderly.getDeletedAt() != null) {
      revokeRole(elderlyId, coordinatorId, Role.FAMILY_COORDINATOR);
      return;
    }

    if (findExistingByJdbc(elderlyId, coordinatorId) != null) {
      return;
    }

    upsertMembership(
        elderlyId, coordinatorId, MembershipStatus.ACTIVE, Set.of(Role.FAMILY_COORDINATOR));
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void syncFromAssignment(CaregiverAssignment assignment) {
    if (assignment == null
        || assignment.getElderly() == null
        || assignment.getElderly().getId() == null
        || assignment.getCaregiver() == null
        || assignment.getCaregiver().getId() == null) {
      return;
    }
    UUID elderlyId = assignment.getElderly().getId();
    UUID caregiverId = assignment.getCaregiver().getId();

    if (assignment.getDeletedAt() != null) {
      revokeRole(elderlyId, caregiverId, Role.CAREGIVER);
      return;
    }

    MembershipStatus targetStatus =
        assignment.getStatus() == AssignmentStatus.ACTIVE
            ? MembershipStatus.ACTIVE
            : MembershipStatus.INACTIVE;

    UUID candidateId = assignment.getId() != null ? assignment.getId() : UUID.randomUUID();
    var params =
        new MapSqlParameterSource()
            .addValue("id", candidateId)
            .addValue("elderlyId", elderlyId)
            .addValue("userId", caregiverId)
            .addValue("status", targetStatus.name());

    jdbc.update(
        """
        INSERT INTO care_memberships (id, elderly_id, user_id, roles, status, created_at, updated_at, deleted_at)
        VALUES (:id, :elderlyId, :userId, '["CAREGIVER"]', :status, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, NULL)
        ON CONFLICT (elderly_id, user_id) DO UPDATE
          SET roles = CASE
                WHEN care_memberships.deleted_at IS NOT NULL THEN '["CAREGIVER"]'
                WHEN care_memberships.roles NOT LIKE '%CAREGIVER%' THEN '["CAREGIVER","FAMILY_COORDINATOR"]'
                ELSE care_memberships.roles
              END,
              status = CASE
                WHEN care_memberships.deleted_at IS NULL
                 AND care_memberships.roles LIKE '%FAMILY_COORDINATOR%'
                 AND care_memberships.status = 'ACTIVE'
                THEN 'ACTIVE'
                ELSE EXCLUDED.status
              END,
              deleted_at = NULL,
              updated_at = CURRENT_TIMESTAMP
        """,
        params);
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void revokeRole(UUID elderlyId, UUID userId, Role roleToRemove) {
    ExistingMembershipRow existing = findExistingByJdbc(elderlyId, userId);
    if (existing == null) {
      return;
    }
    Set<Role> remaining = CareMembership.parseRoles(existing.roles());
    remaining.remove(roleToRemove);

    LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
    if (remaining.isEmpty()) {
      jdbc.update(
          """
          UPDATE care_memberships
          SET status = 'REVOKED',
              deleted_at = :now,
              updated_at = :now
          WHERE id = :id
          """,
          new MapSqlParameterSource()
              .addValue("id", existing.id())
              .addValue("now", Timestamp.valueOf(now)));
    } else {
      jdbc.update(
          """
          UPDATE care_memberships
          SET roles = :roles,
              updated_at = :now
          WHERE id = :id
          """,
          new MapSqlParameterSource()
              .addValue("id", existing.id())
              .addValue("roles", CareMembership.serializeRoles(remaining))
              .addValue("now", Timestamp.valueOf(now)));
    }
  }
}
