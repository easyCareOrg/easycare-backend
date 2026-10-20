package com.oreodoble.kedeia_backend.repository;

import com.oreodoble.kedeia_backend.model.Routine;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoutineRepository extends JpaRepository<Routine, UUID> {

  List<Routine> findAllByElderlyIdOrderByScheduledTimeAsc(UUID elderlyId);
}
