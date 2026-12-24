package com.bms.platform.iam.web;

import com.bms.platform.iam.app.CurrentUserService;
import com.bms.platform.iam.web.dto.CurrentUserResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 当前用户（GET /me）。
 */
@RestController
@RequestMapping("/api/v1")
public class MeController {

    private final CurrentUserService currentUserService;

    private final IamWebMapper mapper;

    public MeController(CurrentUserService currentUserService, IamWebMapper mapper) {
        this.currentUserService = currentUserService;
        this.mapper = mapper;
    }

    @GetMapping("/me")
    public CurrentUserResponse me() {
        return mapper.toResponse(currentUserService.current());
    }
}
