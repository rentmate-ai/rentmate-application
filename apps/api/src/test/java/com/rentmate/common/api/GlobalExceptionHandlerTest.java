package com.rentmate.common.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import org.apache.catalina.connector.ClientAbortException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void ignoresAsyncRequestNotUsableException() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(RequestIdFilter.REQUEST_ID_ATTR, "req-abort-1");

        ResponseEntity<Void> response = handler.handleAsyncRequestNotUsable(
                new AsyncRequestNotUsableException("ServletOutputStream failed to flush"), request);

        assertNull(response);
    }

    @Test
    void ignoresWrappedClientAbortExceptionInUnexpectedHandler() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(RequestIdFilter.REQUEST_ID_ATTR, "req-abort-2");
        ClientAbortException abort = new ClientAbortException(new IOException("Connection reset by peer"));

        ResponseEntity<ApiError> response = handler.handleUnexpected(new RuntimeException(abort), request);

        assertNull(response);
    }

    @Test
    void returnsInternalErrorForGenuineUnexpectedExceptions() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(RequestIdFilter.REQUEST_ID_ATTR, "req-err-1");

        ResponseEntity<ApiError> response = handler.handleUnexpected(new IllegalStateException("boom"), request);

        assertNotNull(response);
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertEquals("INTERNAL_ERROR", response.getBody().error().code());
        assertEquals("req-err-1", response.getBody().error().requestId());
    }
}
