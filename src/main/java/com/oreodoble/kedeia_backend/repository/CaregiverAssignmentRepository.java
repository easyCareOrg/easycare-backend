package com.oreodoble.kedeia_backend.repository;

import com.oreodoble.kedeia_backend.model.CaregiverAssignment;
import com.oreodoble.kedeia_backend.model.enums.AssignmentStatus;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CaregiverAssignmentRepository extends JpaRepository<CaregiverAssignment, UUID> {

  List<CaregiverAssignment> findByCaregiverIdAndStatus(UUID caregiverId, AssignmentStatus status);

  List<CaregiverAssignment> findByElderlyIdAndStatus(UUID elderlyId, AssignmentStatus status);

  boolean existsByElderlyIdAndCaregiverIdAndStatus(
      UUID elderlyId, UUID caregiverId, AssignmentStatus status);
}
