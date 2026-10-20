package com.oreodoble.kedeia_backend.repository;

import com.oreodoble.kedeia_backend.model.Elderly;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ElderlyRepository extends JpaRepository<Elderly, UUID> {

  List<Elderly> findAllByFamilyCoordinatorId(UUID familyCoordinatorId);

  Optional<Elderly> findByIdAndFamilyCoordinatorId(UUID id, UUID familyCoordinatorId);
}
