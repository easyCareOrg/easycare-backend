package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.CareMembership;
import com.oreodoble.easycare_backend.model.enums.MembershipStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CareMembershipRepository extends JpaRepository<CareMembership, UUID> {

  Optional<CareMembership> findByElderlyIdAndUserIdAndStatus(
      UUID elderlyId, UUID userId, MembershipStatus status);

  Optional<CareMembership> findByElderlyIdAndUserId(UUID elderlyId, UUID userId);

  List<CareMembership> findByElderlyIdAndStatus(UUID elderlyId, MembershipStatus status);

  @Query(
      """
      SELECT m FROM CareMembership m
      JOIN FETCH m.user
      WHERE m.elderly.id = :elderlyId AND m.status = :status
      """)
  List<CareMembership> findByElderlyIdAndStatusWithUser(
      @Param("elderlyId") UUID elderlyId, @Param("status") MembershipStatus status);

  List<CareMembership> findByUserIdAndStatus(UUID userId, MembershipStatus status);

  /**
   * Busca incluso registros con deleted_at != null (ignorando @SQLRestriction) para evitar
   * DataIntegrityViolationException sobre uk_care_memberships_elderly_user al reactivar o hacer
   * upsert de membresías.
   */
  @Query(
      value =
          "SELECT * FROM care_memberships WHERE elderly_id = :elderlyId AND user_id = :userId LIMIT 1",
      nativeQuery = true)
  Optional<CareMembership> findAnyByElderlyIdAndUserIdIncludingDeleted(
      @Param("elderlyId") UUID elderlyId, @Param("userId") UUID userId);
}
