package com.bms.platform.shared.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class TraceIdFilterTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new DemoController())
                .addFilters(new TraceIdFilter())
                .build();
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Test
    void doFilter_whenUpstreamTraceIdPresent_shouldReuseIt() throws Exception {
        mockMvc.perform(get("/demo/trace").header(TraceId.HEADER, "4bf92f3577b34da6"))
                .andExpect(status().isOk())
                .andExpect(header().string(TraceId.HEADER, "4bf92f3577b34da6"))
                .andExpect(content().string("4bf92f3577b34da6"));
    }

    @Test
    void doFilter_whenNoTraceId_shouldGenerateHexAndExposeInMdc() throws Exception {
        String body = mockMvc.perform(get("/demo/trace"))
                .andExpect(status().isOk())
                .andExpect(header().exists(TraceId.HEADER))
                .andReturn().getResponse().getContentAsString();

        org.assertj.core.api.Assertions.assertThat(body).matches("[0-9a-f]{16}");
    }

    @Test
    void doFilter_whenTraceIdInvalid_shouldIgnoreAndGenerateNew() throws Exception {
        String body = mockMvc.perform(get("/demo/trace").header(TraceId.HEADER, "not-a-trace-id"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        org.assertj.core.api.Assertions.assertThat(body).matches("[0-9a-f]{16}");
    }

    @Test
    void doFilter_afterRequest_shouldClearMdc() throws Exception {
        mockMvc.perform(get("/demo/trace")).andExpect(status().isOk());

        org.assertj.core.api.Assertions.assertThat(MDC.get(TraceId.MDC_KEY)).isNull();
    }

    @RestController
    static class DemoController {

        @GetMapping(value = "/demo/trace", produces = MediaType.TEXT_PLAIN_VALUE)
        String trace() {
            return String.valueOf(MDC.get(TraceId.MDC_KEY));
        }
    }
}
