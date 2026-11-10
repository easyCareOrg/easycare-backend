package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.CareInvitation;
import com.oreodoble.easycare_backend.model.enums.InvitationStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CareInvitationRepository extends JpaRepository<CareInvitation, UUID> {

  Optional<CareInvitation> findByCode(String code);

  boolean existsByCode(String code);

  List<CareInvitation> findAllByElderlyIdAndStatusOrderByCreatedAtDesc(
      UUID elderlyId, InvitationStatus status);

  Optional<CareInvitation> findByIdAndElderlyId(UUID id, UUID elderlyId);
}
