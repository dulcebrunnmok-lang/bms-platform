package com.bms.platform.shared.error;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bms.platform.shared.web.TraceIdFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new DemoController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new TraceIdFilter())
                .build();
    }

    @Test
    void handle_whenResourceMissing_shouldReturn404ProblemDetails() throws Exception {
        mockMvc.perform(get("/demo/missing"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("资源不存在"))
                .andExpect(jsonPath("$.code").value("SYS-404"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void handle_whenBodyInvalid_shouldReturn400WithFieldErrors() throws Exception {
        mockMvc.perform(post("/demo/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("SYS-400"))
                .andExpect(jsonPath("$.errors[0].field").value("name"));
    }

    @Test
    void handle_whenUnexpectedException_shouldNotLeakInternalDetail() throws Exception {
        mockMvc.perform(get("/demo/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("SYS-500"))
                .andExpect(jsonPath("$.detail").value("服务内部错误，请联系管理员"));
    }

    @RestController
    static class DemoController {

        @GetMapping("/demo/missing")
        Map<String, String> missing() {
            throw BizException.notFound("设备不存在");
        }

        @PostMapping("/demo/items")
        Map<String, String> create(@Valid @RequestBody DemoRequest request) {
            return Map.of("name", request.name());
        }

        @GetMapping("/demo/boom")
        Map<String, String> boom() {
            throw new IllegalStateException("数据库密码 db_password=secret");
        }
    }

    record DemoRequest(@NotBlank(message = "名称不能为空") String name) {
    }
}
