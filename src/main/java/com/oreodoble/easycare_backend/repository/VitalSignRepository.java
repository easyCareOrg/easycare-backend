package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.VitalSign;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VitalSignRepository extends JpaRepository<VitalSign, UUID> {}
