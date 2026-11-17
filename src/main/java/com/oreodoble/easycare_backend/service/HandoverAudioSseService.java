package com.oreodoble.easycare_backend.service;

import com.oreodoble.easycare_backend.dto.handover.HandoverAudioResponse;
import com.oreodoble.easycare_backend.mapper.HandoverAudioMapper;
import com.oreodoble.easycare_backend.model.CareMembership;
import com.oreodoble.easycare_backend.model.CaregiverAssignment;
import com.oreodoble.easycare_backend.model.HandoverAudio;
import com.oreodoble.easycare_backend.model.enums.AssignmentStatus;
import com.oreodoble.easycare_backend.model.enums.MembershipStatus;
import com.oreodoble.easycare_backend.repository.CareMembershipRepository;
import com.oreodoble.easycare_backend.repository.CaregiverAssignmentRepository;
import com.oreodoble.easycare_backend.repository.HandoverAudioRepository;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Slf4j
@Service
@RequiredArgsConstructor
public class HandoverAudioSseService {

  private static final long SSE_TIMEOUT_MS = 30 * 60 * 1000L;

  private final HandoverAudioRepository handoverAudioRepository;
  private final CareMembershipRepository careMembershipRepository;
  private final CaregiverAssignmentRepository caregiverAssignmentRepository;
  private final CloudinaryStorageService cloudinaryStorageService;
  private final HandoverAudioMapper handoverAudioMapper;
  private final TransactionTemplate transactionTemplate;

  private final Map<UUID, CopyOnWriteArrayList<SseEmitter>> emittersByUser =
      new ConcurrentHashMap<>();

  public SseEmitter subscribe(UUID userId) {
    SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
    CopyOnWriteArrayList<SseEmitter> userEmitters =
        emittersByUser.computeIfAbsent(userId, k -> new CopyOnWriteArrayList<>());
    userEmitters.add(emitter);

    Runnable cleanup = () -> removeEmitter(userId, emitter);
    emitter.onCompletion(cleanup);
    emitter.onTimeout(
        () -> {
          cleanup.run();
          emitter.complete();
        });
    emitter.onError(e -> cleanup.run());

    try {
      emitter.send(
          SseEmitter.event()
              .name("connected")
              .data(Map.of("status", "connected"), MediaType.APPLICATION_JSON));
    } catch (Exception e) {
      cleanup.run();
    }

    return emitter;
  }

  public void publishStatusUpdate(UUID handoverAudioId) {
    NotificationTarget target =
        transactionTemplate.execute(
            status -> {
              HandoverAudio audio = handoverAudioRepository.findById(handoverAudioId).orElse(null);
              if (audio == null) {
                return null;
              }

              UUID elderlyId = audio.getElderly().getId();
              Set<UUID> recipients = new HashSet<>();
              if (audio.getCaregiver() != null && audio.getCaregiver().getId() != null) {
                recipients.add(audio.getCaregiver().getId());
              }
              List<CareMembership> memberships =
                  careMembershipRepository.findByElderlyIdAndStatus(
                      elderlyId, MembershipStatus.ACTIVE);
              for (CareMembership membership : memberships) {
                if (membership.getUser() != null && membership.getUser().getId() != null) {
                  recipients.add(membership.getUser().getId());
                }
              }
              if (audio.getElderly().getFamilyCoordinator() != null
                  && audio.getElderly().getFamilyCoordinator().getId() != null) {
                recipients.add(audio.getElderly().getFamilyCoordinator().getId());
              }
              List<CaregiverAssignment> assignments =
                  caregiverAssignmentRepository.findByElderlyIdAndStatus(
                      elderlyId, AssignmentStatus.ACTIVE);
              for (CaregiverAssignment assignment : assignments) {
                if (assignment.getCaregiver() != null
                    && assignment.getCaregiver().getId() != null) {
                  recipients.add(assignment.getCaregiver().getId());
                }
              }

              HandoverAudioResponse mapped = handoverAudioMapper.toResponse(audio);
              HandoverAudioResponse payload =
                  new HandoverAudioResponse(
                      mapped.id(),
                      mapped.elderlyId(),
                      mapped.caregiverId(),
                      cloudinaryStorageService.toDeliveryUrlOrPassthrough(audio.getAudioUrl()),
                      mapped.urlType(),
                      mapped.processingStatus(),
                      mapped.transcriptionText(),
                      mapped.summaryText(),
                      mapped.extractedTags(),
                      mapped.recordedAt(),
                      mapped.createdAt(),
                      mapped.updatedAt());

              return new NotificationTarget(recipients, payload);
            });

    if (target == null || target.recipients().isEmpty()) {
      return;
    }

    for (UUID userId : target.recipients()) {
      CopyOnWriteArrayList<SseEmitter> emitters = emittersByUser.get(userId);
      if (emitters == null || emitters.isEmpty()) {
        continue;
      }
      for (SseEmitter emitter : emitters) {
        try {
          emitter.send(
              SseEmitter.event()
                  .id(UUID.randomUUID().toString())
                  .name("handover_audio_updated")
                  .data(target.payload(), MediaType.APPLICATION_JSON));
        } catch (Exception e) {
          removeEmitter(userId, emitter);
        }
      }
    }
  }

  @Scheduled(fixedRate = 25_000)
  public void sendHeartbeat() {
    for (Map.Entry<UUID, CopyOnWriteArrayList<SseEmitter>> entry : emittersByUser.entrySet()) {
      UUID userId = entry.getKey();
      for (SseEmitter emitter : entry.getValue()) {
        try {
          emitter.send(SseEmitter.event().comment("heartbeat"));
        } catch (Exception e) {
          removeEmitter(userId, emitter);
        }
      }
    }
  }

  private void removeEmitter(UUID userId, SseEmitter emitter) {
    CopyOnWriteArrayList<SseEmitter> list = emittersByUser.get(userId);
    if (list != null) {
      list.remove(emitter);
      if (list.isEmpty()) {
        emittersByUser.remove(userId, list);
      }
    }
  }

  private record NotificationTarget(Set<UUID> recipients, HandoverAudioResponse payload) {}
}
