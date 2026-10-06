package com.oreodoble.kedeia_backend.repository;

import com.oreodoble.kedeia_backend.model.HandoverAudio;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HandoverAudioRepository extends JpaRepository<HandoverAudio, UUID> {}
