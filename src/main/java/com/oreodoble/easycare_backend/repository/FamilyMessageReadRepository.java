package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.FamilyMessageRead;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FamilyMessageReadRepository extends JpaRepository<FamilyMessageRead, UUID> {}
