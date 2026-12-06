package com.inventory.manager.config;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class RequestIdFilterTest {

    private final RequestIdFilter filter = new RequestIdFilter();

    @Test
    void generatesUuidWhenMissing_propagatesMdc_andCleansUpAfterChain() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/products");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> observedMdc = new AtomicReference<>();

        FilterChain chain = (req, res) -> observedMdc.set(MDC.get(RequestIdFilter.MDC_KEY));
        filter.doFilter(request, response, chain);

        String responseHeader = response.getHeader(RequestIdFilter.HEADER_NAME);
        assertThat(responseHeader).isNotBlank();
        assertThat(observedMdc.get()).isEqualTo(responseHeader);
        assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
    }

    @Test
    void reusesSafeClientRequestId_andRejectsUnsafeCharacters() throws Exception {
        MockHttpServletRequest safeRequest = new MockHttpServletRequest("GET", "/api/health");
        safeRequest.addHeader(RequestIdFilter.HEADER_NAME, "req_2026-12-06.abc");
        MockHttpServletResponse safeResponse = new MockHttpServletResponse();

        filter.doFilter(safeRequest, safeResponse, (req, res) -> {});
        assertThat(safeResponse.getHeader(RequestIdFilter.HEADER_NAME)).isEqualTo("req_2026-12-06.abc");

        MockHttpServletRequest unsafeRequest = new MockHttpServletRequest("GET", "/api/health");
        unsafeRequest.addHeader(RequestIdFilter.HEADER_NAME, "bad\r\ninjected: header");
        MockHttpServletResponse unsafeResponse = new MockHttpServletResponse();

        filter.doFilter(unsafeRequest, unsafeResponse, (req, res) -> {});
        assertThat(unsafeResponse.getHeader(RequestIdFilter.HEADER_NAME))
                .isNotBlank()
                .isNotEqualTo("bad\r\ninjected: header");
    }
}
