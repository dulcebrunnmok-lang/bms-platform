package com.bms.platform.shared.tenant.fixture;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 多租户测试用实体（仅测试代码）：{@code project_id} 由多租户插件自动填充，业务代码不手写。
 */
@TableName("demo_item")
public class DemoItem {

    @TableId(type = IdType.INPUT)
    private Long id;

    @TableField("project_id")
    private Long projectId;

    private String name;

    public DemoItem() {
    }

    public DemoItem(Long id, String name) {
        this.id = id;
        this.name = name;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getProjectId() {
        return projectId;
    }

    public void setProjectId(Long projectId) {
        this.projectId = projectId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
