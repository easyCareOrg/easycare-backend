package com.oreodoble.easycare_backend.sync;

import com.oreodoble.easycare_backend.model.enums.PantryItemStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Validación estricta de los campos de {@code pantry_items} en el push de sync. */
final class PantryItemFields {

  static final int NAME_MAX = 120;
  static final int NOTE_MAX = 200;
  static final int UNIT_MAX = 30;
  static final int BRAND_MAX = 80;
  static final BigDecimal QUANTITY_MAX = new BigDecimal("9999.99");

  private PantryItemFields() {}

  static void validate(Map<String, Object> record) {
    validate(record, false);
  }

  /**
   * Con {@code legacyNullQuantity} (la fila existente ya tiene cantidad NULL) se admite que el
   * cliente reenvíe la cantidad nula, p. ej. al marcar como comprado un producto antiguo.
   */
  static void validate(Map<String, Object> record, boolean legacyNullQuantity) {
    if (record == null) {
      throw badRequest("Registro de producto no válido.");
    }
    normalizeName(Objects.toString(record.get("name"), null));
    normalizeNote(Objects.toString(record.get("note"), null));
    if (!(legacyNullQuantity && record.get("quantity") == null)) {
      normalizeQuantity(record.get("quantity"));
    }
    normalizeUnit(Objects.toString(record.get("unit"), null));
    normalizeBrand(Objects.toString(record.get("brand"), null));
    parseStatus(record.get("status"));
  }

  static BigDecimal normalizeQuantity(Object raw) {
    if (raw == null) {
      throw badRequest("La cantidad es obligatoria.");
    }
    BigDecimal quantity;
    if (raw instanceof BigDecimal decimal) {
      quantity = decimal;
    } else if (raw instanceof Integer || raw instanceof Long || raw instanceof Short) {
      quantity = BigDecimal.valueOf(((Number) raw).longValue());
    } else if (raw instanceof Double || raw instanceof Float) {
      double value = ((Number) raw).doubleValue();
      if (Double.isNaN(value) || Double.isInfinite(value)) {
        throw invalidQuantity();
      }
      quantity = BigDecimal.valueOf(value);
    } else {
      // Un texto numérico no vale: el cliente debe enviar un número JSON.
      throw invalidQuantity();
    }
    if (quantity.signum() <= 0
        || quantity.stripTrailingZeros().scale() > 2
        || quantity.compareTo(QUANTITY_MAX) > 0) {
      throw invalidQuantity();
    }
    return quantity.setScale(2, RoundingMode.UNNECESSARY);
  }

  /** Devuelve {@code null} si la unidad está vacía o solo tiene espacios. */
  static String normalizeUnit(String raw) {
    String unit = raw == null ? "" : raw.trim();
    if (unit.isEmpty()) {
      return null;
    }
    if (unit.length() > UNIT_MAX) {
      throw badRequest("La unidad no puede superar 30 caracteres.");
    }
    return unit;
  }

  /** Devuelve {@code null} si la marca está vacía o solo tiene espacios. */
  static String normalizeBrand(String raw) {
    String brand = raw == null ? "" : raw.trim();
    if (brand.isEmpty()) {
      return null;
    }
    if (brand.length() > BRAND_MAX) {
      throw badRequest("La marca no puede superar 80 caracteres.");
    }
    return brand;
  }

  static String normalizeName(String raw) {
    String name = raw == null ? "" : raw.trim();
    if (name.isEmpty()) {
      throw badRequest("El nombre del producto es obligatorio.");
    }
    if (name.length() > NAME_MAX) {
      throw badRequest("El nombre no puede superar 120 caracteres.");
    }
    return name;
  }

  /** Devuelve {@code null} si la nota está vacía o solo tiene espacios. */
  static String normalizeNote(String raw) {
    String note = raw == null ? "" : raw.trim();
    if (note.isEmpty()) {
      return null;
    }
    if (note.length() > NOTE_MAX) {
      throw badRequest("La nota no puede superar 200 caracteres.");
    }
    return note;
  }

  static PantryItemStatus parseStatus(Object raw) {
    String value = Objects.toString(raw, "").trim().toUpperCase(Locale.ROOT);
    try {
      return PantryItemStatus.valueOf(value);
    } catch (IllegalArgumentException ex) {
      throw badRequest("Estado de producto no válido.");
    }
  }

  private static ResponseStatusException invalidQuantity() {
    return badRequest(
        "La cantidad debe ser un número mayor que 0, con hasta 2 decimales y como máximo 9999,99.");
  }

  private static ResponseStatusException badRequest(String message) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }
}
