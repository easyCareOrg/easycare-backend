package com.oreodoble.easycare_backend.model;

import com.oreodoble.easycare_backend.model.enums.PantryItemStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

/**
 * Producto de la lista de despensa compartida del círculo. Cualquier miembro activo puede añadirlo,
 * marcarlo o borrarlo.
 */
@Entity
@Table(
    name = "pantry_items",
    indexes = {@Index(name = "idx_pantry_items_elderly_id", columnList = "elderly_id")})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(
    sql =
        "UPDATE pantry_items SET deleted_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id=?")
@SQLRestriction("deleted_at IS NULL")
public class PantryItem extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "elderly_id", nullable = false)
  private Elderly elderly;

  @Column(name = "name", nullable = false, length = 120)
  private String name;

  @Column(name = "note", length = 200)
  private String note;

  // Nullable en columna: existen filas anteriores a la cantidad; la validación la exige al
  // escribir.
  @Column(name = "quantity", precision = 8, scale = 2)
  private BigDecimal quantity;

  @Column(name = "unit", length = 30)
  private String unit;

  @Column(name = "brand", length = 80)
  private String brand;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false)
  private PantryItemStatus status;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "added_by", nullable = false)
  private User addedBy;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "bought_by")
  private User boughtBy;

  @Column(name = "bought_at")
  private LocalDateTime boughtAt;
}
