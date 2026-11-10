package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.Elderly;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ElderlyRepository extends JpaRepository<Elderly, UUID> {

  List<Elderly> findAllByFamilyCoordinatorIdOrderByFirstNameAsc(UUID coordinatorId);

  @Query(
      """
      SELECT e FROM Elderly e
      WHERE EXISTS (
        SELECT 1 FROM CareMembership cm
        WHERE cm.elderly = e
          AND cm.user.id = :userId
          AND cm.status = com.oreodoble.easycare_backend.model.enums.MembershipStatus.ACTIVE
          AND cm.roles LIKE CONCAT('%', :roleName, '%')
      )
      ORDER BY e.firstName ASC
      """)
  List<Elderly> findAllByActiveMemberRoleOrderByFirstNameAsc(
      @Param("userId") UUID userId, @Param("roleName") String roleName);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<Elderly> findLockedById(UUID id);
}
