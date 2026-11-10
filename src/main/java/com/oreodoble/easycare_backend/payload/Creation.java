package com.oreodoble.easycare_backend.payload;

import java.util.function.Function;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

public record Creation<T>(T value, boolean created) {

  public <R> Creation<R> map(Function<T, R> mapper) {
    return new Creation<>(mapper.apply(value), created);
  }

  public ResponseEntity<ApiResponse<T>> toResponseEntity() {
    return created
        ? ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created(value))
        : ResponseEntity.ok(ApiResponse.ok(value));
  }
}
