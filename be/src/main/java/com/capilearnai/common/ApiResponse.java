package com.capilearnai.common;

import java.time.Instant;
import java.util.Map;

/**
 * Uniform envelope for every API response.
 * Success: {"success": true, "data": ..., "error": null, "timestamp": "..."}
 * Failure: {"success": false, "data": null, "error": {"code": "...", "message": "...", "fieldErrors": {...}}, ...}
 */
public record ApiResponse<T>(boolean success, T data, ErrorBody error, String timestamp) {

    public record ErrorBody(String code, String message, Map<String, String> fieldErrors) {
    }

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, null, Instant.now().toString());
    }

    public static <T> ApiResponse<T> error(String code, String message) {
        return error(code, message, Map.of());
    }

    public static <T> ApiResponse<T> error(String code, String message, Map<String, String> fieldErrors) {
        return new ApiResponse<>(false, null, new ErrorBody(code, message, fieldErrors), Instant.now().toString());
    }
}
