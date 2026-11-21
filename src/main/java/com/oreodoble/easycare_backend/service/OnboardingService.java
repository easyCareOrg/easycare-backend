package com.oreodoble.easycare_backend.service;

import com.oreodoble.easycare_backend.auth.AuthService;
import com.oreodoble.easycare_backend.auth.dto.AuthResponse;
import com.oreodoble.easycare_backend.dto.onboarding.AcceptInvitationRequest;
import com.oreodoble.easycare_backend.dto.onboarding.CreateCircleRequest;
import com.oreodoble.easycare_backend.dto.onboarding.CreateInvitationRequest;
import com.oreodoble.easycare_backend.dto.onboarding.InvitationResponse;
import com.oreodoble.easycare_backend.dto.onboarding.OnboardingCircleResponse;
import com.oreodoble.easycare_backend.model.CareInvitation;
import com.oreodoble.easycare_backend.model.CareMembership;
import com.oreodoble.easycare_backend.model.CaregiverAssignment;
import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.model.enums.AssignmentStatus;
import com.oreodoble.easycare_backend.model.enums.InvitationStatus;
import com.oreodoble.easycare_backend.model.enums.MembershipStatus;
import com.oreodoble.easycare_backend.model.enums.Role;
import com.oreodoble.easycare_backend.repository.CareInvitationRepository;
import com.oreodoble.easycare_backend.repository.CaregiverAssignmentRepository;
import com.oreodoble.easycare_backend.repository.ElderlyRepository;
import com.oreodoble.easycare_backend.repository.UserRepository;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class OnboardingService {

  private static final String INVITE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  private static final int INVITE_CODE_LENGTH = 6;
  private static final int INVITE_TTL_DAYS = 7;
  private static final int MAX_CODE_ATTEMPTS = 32;
  private static final SecureRandom SECURE_RANDOM = new SecureRandom();

  private final ElderlyRepository elderlyRepository;
  private final UserRepository userRepository;
  private final CaregiverAssignmentRepository assignmentRepository;
  private final CareInvitationRepository invitationRepository;
  private final CareMembershipService membershipService;
  private final ElderlyAccessService elderlyAccessService;
  private final AuthService authService;
  private final NamedParameterJdbcTemplate jdbc;

  @Transactional
  public OnboardingCircleResponse createCircle(UUID userId, CreateCircleRequest request) {
    lockUserRow(userId);
    User user =
        userRepository
            .findById(userId)
            .orElseThrow(
                () -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Usuario no válido"));

    assertNotElderlyAccount(user);

    String bloodType = normalizeBloodType(request.bloodType());
    Elderly elderly =
        elderlyRepository.save(
            Elderly.builder()
                .familyCoordinator(user)
                .firstName(request.firstName().trim())
                .lastName(request.lastName().trim())
                .birthDate(request.birthDate())
                .bloodType(bloodType)
                .allergies(blankToNull(request.allergies()))
                .sipNumber(blankToNull(request.sipNumber()))
                .pathologies(blankToNull(request.pathologies()))
                .doctorName(blankToNull(request.doctorName()))
                .doctorPhone(blankToNull(request.doctorPhone()))
                .build());

    Set<Role> roles = EnumSet.of(Role.FAMILY_COORDINATOR);
    if (request.alsoCaregiver()) {
      roles.add(Role.CAREGIVER);
      ensureActiveCaregiverAssignment(elderly, user);
    }

    scheduleMembershipUpsert(elderly.getId(), user.getId(), roles);

    user.setOnboardingComplete(true);
    if (user.getRole() == null) {
      user.setRole(Role.FAMILY_COORDINATOR);
    }
    User savedUser = userRepository.save(user);
    AuthResponse auth = authService.issueTokensForUser(savedUser);

    return new OnboardingCircleResponse(
        elderly.getId(), elderly.getFirstName(), Set.copyOf(roles), auth);
  }

  @Transactional
  public InvitationResponse createInvitation(
      UUID elderlyId, UUID userId, CreateInvitationRequest request) {
    Elderly elderly = elderlyAccessService.findOwnedBy(elderlyId, userId);
    User creator =
        userRepository
            .findById(userId)
            .orElseThrow(
                () -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Usuario no válido"));

    Set<Role> roles = EnumSet.copyOf(request.roles());
    if (roles.isEmpty()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debes indicar al menos un rol");
    }
    validateInvitationRoles(roles);

    LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
    CareInvitation invitation =
        invitationRepository.save(
            CareInvitation.builder()
                .code(generateUniqueCode())
                .elderly(elderly)
                .createdByUser(creator)
                .roles(CareMembership.serializeRoles(roles))
                .status(InvitationStatus.PENDING)
                .expiresAt(now.plusDays(INVITE_TTL_DAYS))
                .build());

    return toInvitationResponse(invitation, elderly);
  }

  @Transactional
  public List<InvitationResponse> listPendingInvitations(UUID elderlyId, UUID userId) {
    Elderly elderly = elderlyAccessService.findOwnedBy(elderlyId, userId);
    LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);

    List<CareInvitation> invitations =
        invitationRepository.findAllByElderlyIdAndStatusOrderByCreatedAtDesc(
            elderlyId, InvitationStatus.PENDING);

    return invitations.stream()
        .filter(
            invitation -> {
              if (!invitation.getExpiresAt().isAfter(now)) {
                invitation.setStatus(InvitationStatus.EXPIRED);
                invitationRepository.save(invitation);
                return false;
              }
              return true;
            })
        .map(invitation -> toInvitationResponse(invitation, elderly))
        .toList();
  }

  @Transactional
  public void revokeInvitation(UUID elderlyId, UUID invitationId, UUID userId) {
    elderlyAccessService.findOwnedBy(elderlyId, userId);

    CareInvitation invitation =
        invitationRepository
            .findByIdAndElderlyId(invitationId, elderlyId)
            .orElseThrow(
                () ->
                    new ResponseStatusException(HttpStatus.NOT_FOUND, "Invitación no encontrada"));

    if (invitation.getStatus() != InvitationStatus.PENDING) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Solo se pueden cancelar invitaciones pendientes");
    }

    invitation.setStatus(InvitationStatus.REVOKED);
    invitationRepository.save(invitation);
  }

  private InvitationResponse toInvitationResponse(CareInvitation invitation, Elderly elderly) {
    return new InvitationResponse(
        invitation.getId(),
        invitation.getCode(),
        elderly.getId(),
        elderly.getFirstName() + " " + elderly.getLastName(),
        CareMembership.parseRoles(invitation.getRoles()),
        invitation.getExpiresAt());
  }

  @Transactional
  public OnboardingCircleResponse acceptInvitation(UUID userId, AcceptInvitationRequest request) {
    // Same lock order as createCircle: user row first, then invitation/ficha.
    lockUserRow(userId);
    User user =
        userRepository
            .findById(userId)
            .orElseThrow(
                () -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Usuario no válido"));

    String code = request.code().trim().toUpperCase();
    // Serialize concurrent accepts of the same code and exclusivity checks for ELDERLY.
    lockInvitationByCode(code);
    CareInvitation invitation =
        invitationRepository
            .findByCode(code)
            .orElseThrow(
                () ->
                    new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Código de invitación no válido"));

    LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
    if (invitation.getStatus() != InvitationStatus.PENDING) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Esta invitación ya no está disponible");
    }
    if (!invitation.getExpiresAt().isAfter(now)) {
      invitation.setStatus(InvitationStatus.EXPIRED);
      invitationRepository.save(invitation);
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La invitación ha caducado");
    }
    if (invitation.getCreatedByUser() != null
        && user.getId().equals(invitation.getCreatedByUser().getId())) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "No puedes canjear una invitación creada por ti mismo");
    }

    Set<Role> roles = CareMembership.parseRoles(invitation.getRoles());
    if (roles.isEmpty()) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "La invitación no tiene roles válidos");
    }
    validateInvitationRoles(roles);

    Elderly elderly = invitation.getElderly();
    lockElderlyRow(elderly.getId());

    boolean elderlyInvite = roles.contains(Role.ELDERLY);
    if (elderlyInvite) {
      assertCanAcceptElderlyInvitation(user, elderly.getId());
    } else {
      assertCanAcceptOperationalInvitation(user);
    }

    membershipService.upsertMembershipInCurrentTransaction(
        elderly.getId(), user.getId(), MembershipStatus.ACTIVE, roles);

    if (roles.contains(Role.CAREGIVER)) {
      ensureActiveCaregiverAssignment(elderly, user);
    }

    invitation.setStatus(InvitationStatus.ACCEPTED);
    invitation.setAcceptedByUser(user);
    invitation.setAcceptedAt(now);
    invitationRepository.save(invitation);

    user.setOnboardingComplete(true);
    if (elderlyInvite) {
      user.setRole(Role.ELDERLY);
    } else if (user.getRole() == null) {
      user.setRole(
          roles.contains(Role.FAMILY_COORDINATOR) ? Role.FAMILY_COORDINATOR : Role.CAREGIVER);
    }
    User savedUser = userRepository.save(user);
    AuthResponse auth = authService.issueTokensForUser(savedUser);

    return new OnboardingCircleResponse(
        elderly.getId(), elderly.getFirstName(), Set.copyOf(roles), auth);
  }

  /**
   * Hard-deletes the user and any circles created by them so the same email / Google account can
   * repeat onboarding from scratch.
   */
  @Transactional
  public void deleteAccount(UUID userId) {
    MapSqlParameterSource userParam = new MapSqlParameterSource("userId", userId);

    List<UUID> ownedElderlyIds =
        jdbc.query(
            "SELECT id FROM elderlies WHERE family_coordinator_id = :userId",
            userParam,
            (rs, rowNum) -> rs.getObject("id", UUID.class));

    if (!ownedElderlyIds.isEmpty()) {
      MapSqlParameterSource elderlyParam = new MapSqlParameterSource("elderlyIds", ownedElderlyIds);

      jdbc.update(
          """
          DELETE FROM medication_logs
          WHERE prescription_id IN (
            SELECT id FROM prescriptions
            WHERE elderly_id IN (:elderlyIds)
               OR medication_id IN (SELECT id FROM medications WHERE elderly_id IN (:elderlyIds))
          )
          """,
          elderlyParam);
      jdbc.update(
          """
          DELETE FROM prescriptions
          WHERE elderly_id IN (:elderlyIds)
             OR medication_id IN (SELECT id FROM medications WHERE elderly_id IN (:elderlyIds))
          """,
          elderlyParam);
      jdbc.update("DELETE FROM medications WHERE elderly_id IN (:elderlyIds)", elderlyParam);
      jdbc.update(
          """
          DELETE FROM daily_tasks
          WHERE elderly_id IN (:elderlyIds)
             OR routine_id IN (SELECT id FROM routines WHERE elderly_id IN (:elderlyIds))
          """,
          elderlyParam);
      jdbc.update("DELETE FROM routines WHERE elderly_id IN (:elderlyIds)", elderlyParam);
      jdbc.update("DELETE FROM vital_signs WHERE elderly_id IN (:elderlyIds)", elderlyParam);
      jdbc.update("DELETE FROM incidents WHERE elderly_id IN (:elderlyIds)", elderlyParam);
      jdbc.update("DELETE FROM log_entries WHERE elderly_id IN (:elderlyIds)", elderlyParam);
      jdbc.update("DELETE FROM handover_audios WHERE elderly_id IN (:elderlyIds)", elderlyParam);
      jdbc.update("DELETE FROM visits WHERE elderly_id IN (:elderlyIds)", elderlyParam);
      // Legacy branch installs may still hold care_visits rows with FK to elderlies.
      Boolean legacyCareVisits =
          jdbc.getJdbcTemplate()
              .queryForObject(
                  "SELECT to_regclass('public.care_visits') IS NOT NULL", Boolean.class);
      if (Boolean.TRUE.equals(legacyCareVisits)) {
        jdbc.update("DELETE FROM care_visits WHERE elderly_id IN (:elderlyIds)", elderlyParam);
      }
      jdbc.update("DELETE FROM care_shifts WHERE elderly_id IN (:elderlyIds)", elderlyParam);
      jdbc.update("DELETE FROM care_invitations WHERE elderly_id IN (:elderlyIds)", elderlyParam);
      jdbc.update(
          "DELETE FROM caregiver_assignments WHERE elderly_id IN (:elderlyIds)", elderlyParam);
      jdbc.update("DELETE FROM care_memberships WHERE elderly_id IN (:elderlyIds)", elderlyParam);
      jdbc.update("DELETE FROM elderlies WHERE id IN (:elderlyIds)", elderlyParam);
    }

    jdbc.update(
        "UPDATE care_invitations SET accepted_by_user_id = NULL WHERE accepted_by_user_id = :userId",
        userParam);
    jdbc.update("DELETE FROM care_invitations WHERE created_by_user_id = :userId", userParam);
    jdbc.update(
        "UPDATE daily_tasks SET caregiver_id = NULL WHERE caregiver_id = :userId", userParam);
    jdbc.update("DELETE FROM medication_logs WHERE caregiver_id = :userId", userParam);
    jdbc.update("DELETE FROM vital_signs WHERE caregiver_id = :userId", userParam);
    jdbc.update("DELETE FROM incidents WHERE caregiver_id = :userId", userParam);
    jdbc.update("DELETE FROM log_entries WHERE caregiver_id = :userId", userParam);
    jdbc.update("DELETE FROM handover_audios WHERE caregiver_id = :userId", userParam);
    jdbc.update("DELETE FROM caregiver_assignments WHERE caregiver_id = :userId", userParam);
    jdbc.update("DELETE FROM care_memberships WHERE user_id = :userId", userParam);
    jdbc.update("DELETE FROM refresh_tokens WHERE user_id = :userId", userParam);
    jdbc.update("DELETE FROM users WHERE id = :userId", userParam);
  }

  private void validateInvitationRoles(Set<Role> roles) {
    if (roles.contains(Role.ELDERLY)) {
      if (roles.size() != 1) {
        throw new ResponseStatusException(
            HttpStatus.BAD_REQUEST, "La invitación de adulto mayor debe ser exclusiva");
      }
      return;
    }
    if (roles.stream()
        .anyMatch(role -> role != Role.CAREGIVER && role != Role.FAMILY_COORDINATOR)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Roles de invitación no válidos");
    }
  }

  private void assertNotElderlyAccount(User user) {
    if (user.getRole() == Role.ELDERLY || hasActiveElderlyMembership(user.getId())) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Una cuenta de adulto mayor no puede crear círculos");
    }
  }

  private void assertCanAcceptElderlyInvitation(User user, UUID elderlyId) {
    if (user.getRole() == Role.CAREGIVER || user.getRole() == Role.FAMILY_COORDINATOR) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Una cuenta operativa no puede convertirse en adulto mayor");
    }
    if (hasActiveOperationalMembership(user.getId())) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Una cuenta operativa no puede convertirse en adulto mayor");
    }

    List<UUID> activeElderlyMemberships =
        jdbc.query(
            """
            SELECT elderly_id FROM care_memberships
            WHERE user_id = :userId
              AND status = 'ACTIVE'
              AND deleted_at IS NULL
              AND roles LIKE '%ELDERLY%'
            FOR UPDATE
            """,
            new MapSqlParameterSource("userId", user.getId()),
            (rs, rowNum) -> rs.getObject("elderly_id", UUID.class));
    for (UUID activeElderlyId : activeElderlyMemberships) {
      if (!activeElderlyId.equals(elderlyId)) {
        throw new ResponseStatusException(
            HttpStatus.BAD_REQUEST, "Ya tienes una ficha de adulto mayor activa");
      }
    }

    List<UUID> existingAccountForElderly =
        jdbc.query(
            """
            SELECT user_id FROM care_memberships
            WHERE elderly_id = :elderlyId
              AND status = 'ACTIVE'
              AND deleted_at IS NULL
              AND roles LIKE '%ELDERLY%'
            FOR UPDATE
            """,
            new MapSqlParameterSource("elderlyId", elderlyId),
            (rs, rowNum) -> rs.getObject("user_id", UUID.class));
    for (UUID existingUserId : existingAccountForElderly) {
      if (!existingUserId.equals(user.getId())) {
        throw new ResponseStatusException(
            HttpStatus.CONFLICT, "Esta ficha ya tiene una cuenta de adulto mayor activa");
      }
    }
  }

  private void assertCanAcceptOperationalInvitation(User user) {
    if (user.getRole() == Role.ELDERLY || hasActiveElderlyMembership(user.getId())) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST,
          "Una cuenta de adulto mayor no puede canjear invitaciones operativas");
    }
  }

  private boolean hasActiveElderlyMembership(UUID userId) {
    Integer count =
        jdbc.queryForObject(
            """
            SELECT count(*) FROM care_memberships
            WHERE user_id = :userId
              AND status = 'ACTIVE'
              AND deleted_at IS NULL
              AND roles LIKE '%ELDERLY%'
            """,
            new MapSqlParameterSource("userId", userId), Integer.class);
    return count != null && count > 0;
  }

  private boolean hasActiveOperationalMembership(UUID userId) {
    Integer count =
        jdbc.queryForObject(
            """
            SELECT count(*) FROM care_memberships
            WHERE user_id = :userId
              AND status = 'ACTIVE'
              AND deleted_at IS NULL
              AND (roles LIKE '%CAREGIVER%' OR roles LIKE '%FAMILY_COORDINATOR%')
            """,
            new MapSqlParameterSource("userId", userId), Integer.class);
    return count != null && count > 0;
  }

  private void lockUserRow(UUID userId) {
    jdbc.query(
        "SELECT id FROM users WHERE id = :id FOR UPDATE",
        new MapSqlParameterSource("id", userId),
        (rs, rowNum) -> rs.getObject("id", UUID.class));
  }

  private void lockInvitationByCode(String code) {
    jdbc.query(
        "SELECT id FROM care_invitations WHERE code = :code FOR UPDATE",
        new MapSqlParameterSource("code", code),
        (rs, rowNum) -> rs.getObject("id", UUID.class));
  }

  private void lockElderlyRow(UUID elderlyId) {
    jdbc.query(
        "SELECT id FROM elderlies WHERE id = :id FOR UPDATE",
        new MapSqlParameterSource("id", elderlyId),
        (rs, rowNum) -> rs.getObject("id", UUID.class));
  }

  private void scheduleMembershipUpsert(UUID elderlyId, UUID userId, Set<Role> roles) {
    Runnable upsert =
        () -> membershipService.upsertMembership(elderlyId, userId, MembershipStatus.ACTIVE, roles);
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              upsert.run();
            }
          });
    } else {
      upsert.run();
    }
  }

  private void ensureActiveCaregiverAssignment(Elderly elderly, User caregiver) {
    UUID elderlyId = elderly.getId();
    UUID caregiverId = caregiver.getId();

    List<UUID> existingIds =
        jdbc.query(
            """
            SELECT id FROM caregiver_assignments
            WHERE elderly_id = :elderlyId AND caregiver_id = :caregiverId
            LIMIT 1
            """,
            new MapSqlParameterSource()
                .addValue("elderlyId", elderlyId)
                .addValue("caregiverId", caregiverId),
            (rs, rowNum) -> rs.getObject("id", UUID.class));

    if (!existingIds.isEmpty()) {
      Timestamp now = Timestamp.valueOf(LocalDateTime.now(ZoneOffset.UTC));
      jdbc.update(
          """
          UPDATE caregiver_assignments
          SET status = 'ACTIVE',
              deleted_at = NULL,
              updated_at = :now
          WHERE id = :id
          """,
          new MapSqlParameterSource().addValue("id", existingIds.getFirst()).addValue("now", now));
      // Reload so the entity listener dual-writes CAREGIVER into care_memberships.
      assignmentRepository
          .findById(existingIds.getFirst())
          .ifPresent(
              assignment -> {
                assignment.setStatus(AssignmentStatus.ACTIVE);
                assignment.setDeletedAt(null);
                assignmentRepository.save(assignment);
              });
      return;
    }

    assignmentRepository.save(
        CaregiverAssignment.builder()
            .elderly(elderly)
            .caregiver(caregiver)
            .status(AssignmentStatus.ACTIVE)
            .build());
  }

  private String generateUniqueCode() {
    for (int attempt = 0; attempt < MAX_CODE_ATTEMPTS; attempt++) {
      StringBuilder code = new StringBuilder(INVITE_CODE_LENGTH);
      for (int i = 0; i < INVITE_CODE_LENGTH; i++) {
        code.append(INVITE_ALPHABET.charAt(SECURE_RANDOM.nextInt(INVITE_ALPHABET.length())));
      }
      String candidate = code.toString();
      if (!invitationRepository.existsByCode(candidate)) {
        return candidate;
      }
    }
    throw new ResponseStatusException(
        HttpStatus.INTERNAL_SERVER_ERROR, "No se pudo generar un código de invitación único");
  }

  private static String normalizeBloodType(String bloodType) {
    if (bloodType == null || bloodType.isBlank()) {
      return null;
    }
    String trimmed = bloodType.trim();
    if ("No lo sé".equalsIgnoreCase(trimmed) || "unknown".equalsIgnoreCase(trimmed)) {
      return null;
    }
    return trimmed;
  }

  private static String blankToNull(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim();
  }
}
