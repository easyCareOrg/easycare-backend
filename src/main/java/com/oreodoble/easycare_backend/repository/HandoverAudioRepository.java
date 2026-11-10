package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.HandoverAudio;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HandoverAudioRepository extends JpaRepository<HandoverAudio, UUID> {}
