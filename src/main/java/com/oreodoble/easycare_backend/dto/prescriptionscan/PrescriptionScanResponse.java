package com.oreodoble.easycare_backend.dto.prescriptionscan;

import com.oreodoble.easycare_backend.model.enums.PrescriptionScanFailureCode;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanProcessingStatus;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanUrlType;
import java.time.LocalDateTime;
import java.util.UUID;

public record PrescriptionScanResponse(
    UUID id,
    UUID elderlyId,
    UUID coordinatorId,
    String imageUrl,
    PrescriptionScanUrlType urlType,
    PrescriptionScanProcessingStatus processingStatus,
    PrescriptionScanFailureCode failureCode,
    String failureMessage,
    LocalDateTime scannedAt,
    LocalDateTime createdAt,
    LocalDateTime updatedAt) {}
