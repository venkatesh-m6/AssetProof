package com.assetproof.common;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * Uniform response envelope (SRS 10.8).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(boolean success, String message, T data, ApiError error) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, null, data, null);
    }

    public static <T> ApiResponse<T> ok(String message, T data) {
        return new ApiResponse<>(true, message, data, null);
    }

    public static ApiResponse<Void> failure(String code, String message, List<ApiError.Detail> details) {
        return new ApiResponse<>(false, null, null, new ApiError(code, message, details == null ? List.of() : details));
    }

    public record ApiError(String code, String message, List<Detail> details) {
        public record Detail(String field, String message) {
        }
    }
}
