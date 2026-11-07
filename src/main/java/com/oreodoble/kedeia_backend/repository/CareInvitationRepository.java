package com.oreodoble.kedeia_backend.repository;

import com.oreodoble.kedeia_backend.model.CareInvitation;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CareInvitationRepository extends JpaRepository<CareInvitation, UUID> {

  Optional<CareInvitation> findByCode(String code);

  boolean existsByCode(String code);
}
