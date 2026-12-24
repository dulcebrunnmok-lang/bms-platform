package com.bms.platform.shared.tenant.fixture;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 多租户测试用 Controller（仅测试代码）：验证跨项目访问返回 404。
 */
@RestController
@RequestMapping("/demo-items")
public class DemoItemController {

    private final DemoItemService service;

    public DemoItemController(DemoItemService service) {
        this.service = service;
    }

    @GetMapping("/{id}")
    public DemoItem get(@PathVariable long id) {
        return service.get(id);
    }

    @GetMapping
    public List<DemoItem> list() {
        return service.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DemoItem create(@RequestBody DemoItem item) {
        return service.create(item);
    }
}
