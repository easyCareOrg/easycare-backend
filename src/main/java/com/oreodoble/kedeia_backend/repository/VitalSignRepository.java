package com.oreodoble.kedeia_backend.repository;

import com.oreodoble.kedeia_backend.model.VitalSign;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VitalSignRepository extends JpaRepository<VitalSign, UUID> {}
