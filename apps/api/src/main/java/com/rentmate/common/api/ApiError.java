package com.rentmate.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(ErrorBody error) {

    public static ApiError of(String code, String message, String requestId) {
        return new ApiError(new ErrorBody(code, message, null, requestId));
    }

    public static ApiError validation(
            String message, Map<String, String> fieldErrors, String requestId) {
        return new ApiError(new ErrorBody("VALIDATION_ERROR", message, fieldErrors, requestId));
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ErrorBody(
            String code, String message, Map<String, String> fieldErrors, String requestId) {}
}
