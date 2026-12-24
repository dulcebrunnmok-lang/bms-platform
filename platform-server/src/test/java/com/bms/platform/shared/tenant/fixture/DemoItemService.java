package com.bms.platform.shared.tenant.fixture;

import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.tenant.TenantIgnore;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * 多租户测试用服务（仅测试代码）：查不到时抛 404，模拟真实模块的资源查询。
 */
@Service
public class DemoItemService {

    private final DemoItemMapper mapper;

    public DemoItemService(DemoItemMapper mapper) {
        this.mapper = mapper;
    }

    /** 当前项目内查询；跨项目的记录不可见，统一返回 404（api-design.md 1.2）。 */
    public DemoItem get(long id) {
        DemoItem item = mapper.selectById(id);
        if (item == null) {
            throw BizException.notFound("资源不存在或无权访问");
        }
        return item;
    }

    public DemoItem create(DemoItem item) {
        mapper.insert(item);
        return item;
    }

    public List<DemoItem> list() {
        return mapper.selectList(null);
    }

    /** 系统级跨项目查询，必须显式使用 TenantIgnore 并说明理由。 */
    public DemoItem getAcrossProjects(long id) {
        return TenantIgnore.call(() -> mapper.selectById(id));
    }
}
