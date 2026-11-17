package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.HandoverExtraction;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HandoverExtractionRepository extends JpaRepository<HandoverExtraction, UUID> {

  List<HandoverExtraction> findAllByHandoverAudioIdAndDeletedAtIsNull(UUID handoverAudioId);

  @Modifying(flushAutomatically = true)
  @Query(
      """
      UPDATE HandoverExtraction e
      SET e.deletedAt = CURRENT_TIMESTAMP
      WHERE e.handoverAudio.id = :handoverAudioId
        AND e.deletedAt IS NULL
      """)
  void softDeleteByHandoverAudioId(@Param("handoverAudioId") UUID handoverAudioId);
}
