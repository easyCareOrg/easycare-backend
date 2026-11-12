package com.oreodoble.easycare_backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

@Entity
@Table(name = "elderlies")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(
    sql =
        "UPDATE elderlies SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id=?")
@SQLRestriction("deleted_at IS NULL")
@EntityListeners(CareMembershipEntityListener.class)
public class Elderly extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "family_coordinator_id", nullable = false)
  private User familyCoordinator;

  @Column(name = "first_name", nullable = false)
  private String firstName;

  @Column(name = "last_name", nullable = false)
  private String lastName;

  @Column(name = "birth_date")
  private LocalDate birthDate;

  @Column(name = "blood_type")
  private String bloodType;

  /** Lista separada por comas, p. ej. "Penicilina, Ibuprofeno". */
  private String allergies;

  /** Número SIP (tarjeta sanitaria), solo dígitos. */
  @Column(name = "sip_number")
  private String sipNumber;

  /** Lista separada por comas, p. ej. "Hipertensión arterial, Diabetes tipo 2". */
  private String pathologies;

  @Column(name = "doctor_name")
  private String doctorName;

  @Column(name = "doctor_phone")
  private String doctorPhone;
}
