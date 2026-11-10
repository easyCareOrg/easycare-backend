package com.oreodoble.easycare_backend.payload;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.http.HttpStatus;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(int status, String message, T data) {

  public static <T> ApiResponse<T> ok(T data) {
    return ok("OK", data);
  }

  public static <T> ApiResponse<T> ok(String message, T data) {
    return new ApiResponse<>(HttpStatus.OK.value(), message, data);
  }

  public static <T> ApiResponse<T> created(T data) {
    return created("Created", data);
  }

  public static <T> ApiResponse<T> created(String message, T data) {
    return new ApiResponse<>(HttpStatus.CREATED.value(), message, data);
  }

  public static <T> ApiResponse<T> error(HttpStatus status, String message) {
    return error(status.value(), message, null);
  }

  public static <T> ApiResponse<T> error(int status, String message, T data) {
    return new ApiResponse<>(status, message, data);
  }
}
