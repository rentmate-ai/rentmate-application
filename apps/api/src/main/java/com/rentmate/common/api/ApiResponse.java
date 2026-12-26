package com.rentmate.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(T data, ResponseMeta meta) {

    public static <T> ApiResponse<T> ok(T data, String requestId) {
        return new ApiResponse<>(data, new ResponseMeta(requestId, null));
    }

    public static <T> ApiResponse<T> ok(T data, String requestId, String nextCursor) {
        return new ApiResponse<>(data, new ResponseMeta(requestId, nextCursor));
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ResponseMeta(String requestId, String nextCursor) {}
}
