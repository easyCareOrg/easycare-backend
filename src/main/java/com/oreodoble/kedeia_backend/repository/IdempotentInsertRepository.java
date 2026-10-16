package com.oreodoble.kedeia_backend.repository;

import com.oreodoble.kedeia_backend.model.BaseEntity;
import com.oreodoble.kedeia_backend.model.Elderly;
import com.oreodoble.kedeia_backend.payload.Creation;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

/**
 * Altas con id generado en cliente. Un reenvío de la misma operación devuelve el registro ya
 * guardado; un id que pertenece a otro adulto mayor responde 409.
 *
 * <p>Debe llamarse dentro de una transacción que ya tenga bloqueado al adulto mayor ({@code
 * ElderlyAccessService.lockOwnedBy}); si no, dos reintentos simultáneos pueden chocar.
 */
@Repository
@RequiredArgsConstructor
public class IdempotentInsertRepository {

  private final EntityManager entityManager;

  public <T extends BaseEntity> Creation<T> insertIfAbsent(
      Class<T> type,
      UUID id,
      UUID elderlyId,
      Function<T, Elderly> elderlyOf,
      Supplier<T> factory) {
    T existing = entityManager.find(type, id);
    if (existing != null) {
      if (!elderlyOf.apply(existing).getId().equals(elderlyId)) {
        throw new ResponseStatusException(HttpStatus.CONFLICT, "Identificador ya en uso");
      }
      return new Creation<>(existing, false);
    }

    T entity = factory.get();
    entity.setId(id);
    // persist y no save(): con id asignado, save() hace merge y sobrescribiría el registro
    // si otra transacción lo inserta entre la comprobación y el guardado
    entityManager.persist(entity);
    entityManager.flush();
    return new Creation<>(entity, true);
  }
}
