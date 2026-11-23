package com.oreodoble.easycare_backend.service;

import com.oreodoble.easycare_backend.model.CareMembership;
import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.FamilyMessage;
import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.model.enums.MembershipStatus;
import com.oreodoble.easycare_backend.repository.CareMembershipRepository;
import com.oreodoble.easycare_backend.repository.FamilyMessageRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@RequiredArgsConstructor
public class FamilyChatService {

  public static final int HISTORY_LIMIT = 500;

  private final FamilyMessageRepository familyMessageRepository;
  private final CareMembershipRepository membershipRepository;
  private final ExpoPushService expoPushService;
  private final CloudinaryStorageService cloudinaryStorageService;
  private final NamedParameterJdbcTemplate jdbc;

  @Transactional
  public void onMessageUpserted(UUID messageId, boolean newlyCreated) {
    if (messageId == null) {
      return;
    }
    familyMessageRepository
        .findById(messageId)
        .ifPresent(
            message -> {
              pruneToLimit(message.getElderly().getId());
              if (newlyCreated) {
                enqueuePushAfterCommit(message);
              }
            });
  }

  /** Best-effort Cloudinary cleanup before soft-deleting a family message. */
  public void destroyMediaBestEffort(UUID messageId) {
    if (messageId == null) {
      return;
    }
    List<Map<String, Object>> rows =
        jdbc.queryForList(
            """
            SELECT media_url FROM family_messages
            WHERE id = :id AND deleted_at IS NULL
            """,
            Map.of("id", messageId));
    for (Map<String, Object> row : rows) {
      Object mediaUrl = row.get("media_url");
      if (mediaUrl != null) {
        cloudinaryStorageService.destroyRef(mediaUrl.toString());
      }
    }
  }

  public void pruneToLimit(UUID elderlyId) {
    if (elderlyId == null) {
      return;
    }

    List<Map<String, Object>> excess =
        jdbc.queryForList(
            """
            SELECT id, media_url FROM (
              SELECT id, media_url,
                     ROW_NUMBER() OVER (ORDER BY created_at DESC, id DESC) AS rn
              FROM family_messages
              WHERE elderly_id = :elderlyId AND deleted_at IS NULL
            ) ranked
            WHERE rn > :limit
            """,
            new MapSqlParameterSource()
                .addValue("elderlyId", elderlyId)
                .addValue("limit", HISTORY_LIMIT));

    for (Map<String, Object> row : excess) {
      Object mediaUrl = row.get("media_url");
      if (mediaUrl != null) {
        cloudinaryStorageService.destroyRef(mediaUrl.toString());
      }
    }

    jdbc.update(
        """
        UPDATE family_messages
        SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP
        WHERE id IN (
          SELECT id FROM (
            SELECT id,
                   ROW_NUMBER() OVER (ORDER BY created_at DESC, id DESC) AS rn
            FROM family_messages
            WHERE elderly_id = :elderlyId AND deleted_at IS NULL
          ) ranked
          WHERE rn > :limit
        )
        """,
        new MapSqlParameterSource()
            .addValue("elderlyId", elderlyId)
            .addValue("limit", HISTORY_LIMIT));
  }

  private void enqueuePushAfterCommit(FamilyMessage message) {
    Elderly elderly = message.getElderly();
    User sender = message.getSender();
    if (elderly == null || sender == null || elderly.getId() == null || sender.getId() == null) {
      return;
    }

    List<UUID> recipients = resolveActiveMemberIds(elderly.getId(), sender.getId());
    if (recipients.isEmpty()) {
      return;
    }

    String elderlyName = displayName(elderly);
    String title = elderlyName.isEmpty() ? "Chat familiar" : "Chat familiar · " + elderlyName;
    String body = pushPreview(message);
    UUID messageId = message.getId();
    UUID elderlyId = elderly.getId();

    Runnable send =
        () -> expoPushService.sendFamilyChatMessage(messageId, elderlyId, title, body, recipients);
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      send.run();
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            send.run();
          }
        });
  }

  private List<UUID> resolveActiveMemberIds(UUID elderlyId, UUID excludeUserId) {
    List<CareMembership> memberships =
        membershipRepository.findByElderlyIdAndStatusWithUser(elderlyId, MembershipStatus.ACTIVE);
    List<UUID> recipients = new ArrayList<>();
    for (CareMembership membership : memberships) {
      if (membership.getUser() == null || membership.getUser().getId() == null) {
        continue;
      }
      UUID userId = membership.getUser().getId();
      if (excludeUserId != null && excludeUserId.equals(userId)) {
        continue;
      }
      recipients.add(userId);
    }
    return recipients;
  }

  private static String displayName(Elderly elderly) {
    String first = elderly.getFirstName() != null ? elderly.getFirstName().trim() : "";
    String last = elderly.getLastName() != null ? elderly.getLastName().trim() : "";
    return (first + " " + last).trim();
  }

  static String pushPreview(FamilyMessage message) {
    boolean isImage =
        message.getContentType() != null
            && "image".equalsIgnoreCase(message.getContentType().trim());
    String body = message.getBody();
    if (body != null && !body.isBlank()) {
      return truncateBody(body);
    }
    if (isImage) {
      return "Imagen";
    }
    return "Nuevo mensaje";
  }

  private static String truncateBody(String body) {
    if (body == null || body.isBlank()) {
      return "Nuevo mensaje";
    }
    String trimmed = body.trim().replaceAll("\\s+", " ");
    if (trimmed.length() <= 120) {
      return trimmed;
    }
    return trimmed.substring(0, 117) + "...";
  }
}
