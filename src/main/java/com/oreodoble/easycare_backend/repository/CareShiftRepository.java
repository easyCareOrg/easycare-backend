package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.CareShift;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CareShiftRepository extends JpaRepository<CareShift, UUID> {}
