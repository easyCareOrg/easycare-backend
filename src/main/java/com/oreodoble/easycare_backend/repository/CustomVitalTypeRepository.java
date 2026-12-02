package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.CustomVitalType;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomVitalTypeRepository extends JpaRepository<CustomVitalType, UUID> {

  List<CustomVitalType> findAllByElderlyIdOrderByNameAsc(UUID elderlyId);
}
