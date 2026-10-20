package com.oreodoble.kedeia_backend.repository;

import com.oreodoble.kedeia_backend.model.Elderly;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface ElderlyRepository extends JpaRepository<Elderly, UUID> {

  List<Elderly> findAllByFamilyCoordinatorIdOrderByFirstNameAsc(UUID coordinatorId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<Elderly> findLockedById(UUID id);
}
