package com.bms.platform.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bms.platform.shared.error.GlobalExceptionHandler;
import com.bms.platform.shared.tenant.TenantContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

class IdempotencyKeyFilterTest {

    private final AtomicInteger executions = new AtomicInteger();

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        InMemoryIdempotencyStore store = new InMemoryIdempotencyStore();
        IdempotencyKeyFilter filter = new IdempotencyKeyFilter(store, Duration.ofMinutes(30), new ObjectMapper());
        mockMvc = MockMvcBuilders.standaloneSetup(new DemoController(executions))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new TraceIdFilter(), filter)
                .build();
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void doFilter_whenSameKeyRepeated_shouldReplayResponseWithoutExecutingTwice() throws Exception {
        mockMvc.perform(post("/demo/items")
                        .header(IdempotencyKeyFilter.HEADER, "key-1")
                        .contentType("application/json")
                        .content("{\"name\":\"AHU-1\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1));

        mockMvc.perform(post("/demo/items")
                        .header(IdempotencyKeyFilter.HEADER, "key-1")
                        .contentType("application/json")
                        .content("{\"name\":\"AHU-1\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string(IdempotencyKeyFilter.REPLAYED_HEADER, "true"))
                .andExpect(header().string("Location", "/demo/items/1"))
                .andExpect(jsonPath("$.id").value(1));

        assertThat(executions).hasValue(1);
    }

    @Test
    void doFilter_whenDifferentKeys_shouldExecuteTwice() throws Exception {
        mockMvc.perform(post("/demo/items")
                        .header(IdempotencyKeyFilter.HEADER, "key-a")
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/demo/items")
                        .header(IdempotencyKeyFilter.HEADER, "key-b")
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isCreated());

        assertThat(executions).hasValue(2);
    }

    @Test
    void doFilter_whenFirstAttemptFailed_shouldReleaseKeyAndAllowRetry() throws Exception {
        mockMvc.perform(post("/demo/reject")
                        .header(IdempotencyKeyFilter.HEADER, "key-fail")
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(post("/demo/reject")
                        .header(IdempotencyKeyFilter.HEADER, "key-fail")
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isUnprocessableEntity());

        assertThat(executions).hasValue(2);
    }

    @RestController
    static class DemoController {

        private final AtomicInteger executions;

        DemoController(AtomicInteger executions) {
            this.executions = executions;
        }

        @PostMapping("/demo/items")
        ResponseEntity<Map<String, Object>> create(@RequestBody(required = false) Map<String, Object> body) {
            int sequence = executions.incrementAndGet();
            return ResponseEntity.status(HttpStatus.CREATED)
                    .header("Location", "/demo/items/" + sequence)
                    .body(Map.of("id", sequence));
        }

        @PostMapping("/demo/reject")
        ResponseEntity<Map<String, Object>> reject() {
            executions.incrementAndGet();
            return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(Map.of("error", "rejected"));
        }
    }
}
