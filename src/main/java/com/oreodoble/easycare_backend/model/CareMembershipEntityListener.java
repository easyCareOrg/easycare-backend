package com.oreodoble.easycare_backend.model;

import com.oreodoble.easycare_backend.model.enums.Role;
import com.oreodoble.easycare_backend.service.CareMembershipService;
import jakarta.persistence.PostPersist;
import jakarta.persistence.PostUpdate;
import jakarta.persistence.PreRemove;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Dual-Write automático hacia {@code care_memberships} cada vez que se crea, actualiza o elimina un
 * {@link Elderly} o un {@link CaregiverAssignment} desde los servicios/controladores existentes.
 */
@Component
public class CareMembershipEntityListener {

  private static CareMembershipService membershipService;

  @Autowired
  public void setMembershipService(@Lazy CareMembershipService service) {
    CareMembershipEntityListener.membershipService = service;
  }

  private void runAfterCommitOrNow(Runnable action) {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              action.run();
            }
          });
    } else {
      action.run();
    }
  }

  @PostPersist
  @PostUpdate
  public void onSave(Object entity) {
    if (membershipService == null) {
      return;
    }
    if (entity instanceof Elderly elderly) {
      runAfterCommitOrNow(() -> membershipService.syncFromElderly(elderly));
    } else if (entity instanceof CaregiverAssignment assignment) {
      runAfterCommitOrNow(() -> membershipService.syncFromAssignment(assignment));
    }
  }

  @PreRemove
  public void onRemove(Object entity) {
    if (membershipService == null) {
      return;
    }
    if (entity instanceof Elderly elderly) {
      if (elderly.getId() != null
          && elderly.getFamilyCoordinator() != null
          && elderly.getFamilyCoordinator().getId() != null) {
        UUID elderlyId = elderly.getId();
        UUID coordinatorId = elderly.getFamilyCoordinator().getId();
        runAfterCommitOrNow(
            () -> membershipService.revokeRole(elderlyId, coordinatorId, Role.FAMILY_COORDINATOR));
      }
    } else if (entity instanceof CaregiverAssignment assignment) {
      if (assignment.getElderly() != null
          && assignment.getElderly().getId() != null
          && assignment.getCaregiver() != null
          && assignment.getCaregiver().getId() != null) {
        UUID elderlyId = assignment.getElderly().getId();
        UUID caregiverId = assignment.getCaregiver().getId();
        runAfterCommitOrNow(
            () -> membershipService.revokeRole(elderlyId, caregiverId, Role.CAREGIVER));
      }
    }
  }
}
