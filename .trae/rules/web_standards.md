# 前端规范（Trae 必须遵守）

> 适用于 `web/`。与 `.trae/rules/project_rules.md` 同时生效；冲突时以项目规则为准。

## 1. 页面骨架

所有业务页面使用统一的工具类（定义在 `web/src/styles/main.css`）：

```vue
<section class="page">
  <header class="page-head">
    <div>
      <h2 class="page-title">页面标题</h2>
      <p class="page-subtitle">一句话说明口径或限制</p>
    </div>
    <div class="toolbar">
      <el-button @click="reload">刷新</el-button>
      <el-button v-if="canWrite" type="primary" @click="openCreate">新建</el-button>
    </div>
  </header>

  <div class="filter-bar">
    <span class="filter-item">条件</span>
    <!-- 筛选控件 -->
    <el-button type="primary" :loading="loading" @click="search">查询</el-button>
    <el-button @click="resetFilters">重置</el-button>
  </div>

  <el-alert v-if="errorMessage != null" :title="errorMessage" type="error" :closable="false" show-icon />

  <ul class="stat-grid">
    <li class="stat-card">
      <div class="stat-label">指标名</div>
      <div class="stat-value">12<span class="stat-unit">kWh</span></div>
      <p class="stat-note">口径说明</p>
    </li>
  </ul>

  <section class="panel">
    <header class="panel-head">
      <h3 class="panel-title">列表</h3>
      <span class="panel-hint">数量/口径</span>
    </header>
    <div class="panel-body"><!-- 表格 / 图表 --></div>
  </section>
</section>
```

禁止自造全局样式类；页面私有样式写在 `<style scoped>`，颜色/圆角/阴影只用 `var(--bms-*)` 变量。

## 2. 列表页验收清单（缺一不可）

- [ ] 统计卡 3~4 张，数值口径在 `stat-note` 里写清
- [ ] 筛选栏含条件 + 查询 + 重置；日期/区间有先后校验
- [ ] 表格 `v-loading` + `empty-text`（或 `el-empty`），长文本 `show-overflow-tooltip`
- [ ] 请求失败用 `el-alert` 展示后端 message（`ApiError.message`），不用 console
- [ ] 分页使用服务端 `page/size`，筛选变化回到第 1 页
- [ ] 写操作按钮受权限控制，二次确认（`ElMessageBox`）与成功提示（`ElMessage`）
- [ ] 金额/用量等数值右对齐、`tabular-nums`、保留可读小数位
- [ ] 有业务价值时提供 CSV 导出（带 BOM，中文 Excel 可直接打开）

## 3. 看板/图表页

- ECharts 按需引入（`echarts/core` + 具体 chart/component），避免整包。
- 容器 `resize` 监听并在 `onBeforeUnmount` 移除与 `dispose`。
- 图表必须有空态（无数据时 `el-empty` 或 `.empty` 文案），不能白屏。
- 图形与表格联动时，共享同一份可见集合（如隐藏曲线同时更新表格状态）。

## 4. 编辑器类页面（组态 / 平面图）

- 页头必须显示：类型、发布状态（未发布 / 已发布 vN / 草稿待发布）、画布尺寸等关键上下文。
- 保存与发布分离；发布前 `ElMessageBox` 确认并说明对运行态的影响。
- 有未保存修改时拦截路由离开与 `beforeunload`。
- 属性面板使用 Element Plus 组件（`el-input` / `el-select` / `el-input-number`），不使用原生控件拼样式。
- 提供快捷键说明入口，快捷键在输入框内不拦截。

## 5. 交互与提示

| 场景 | 用法 |
| --- | --- |
| 成功后轻提示 | `ElMessage.success('已保存')` |
| 危险/不可逆操作 | `ElMessageBox.confirm(..., { type: 'warning' })` |
| 页面级错误 | `<el-alert type="error">` |
| 规则/口径提醒 | `<el-alert type="warning">` 或 `.panel-hint` |

禁止：`window.confirm`、`window.alert`、`window.prompt`、空 `catch {}`、`console.log` 残留。

## 6. 接口与类型

- 请求只写在 `web/src/api/*.ts`，页面只调用 api 方法。
- 类型来自 `web/src/api/generated/*.d.ts`，禁止手写契约类型或 `any` 绕过。
- 错误统一用 `ApiError` 转换文案：`error instanceof ApiError ? error.message : '加载失败，请稍后重试'`。
- 日期参数以 ISO 字符串传给后端；`from` 用 `T00:00:00`，`to` 用 `T23:59:59`。

## 7. 权限与多租户

- 按钮级：`auth.hasPermission('域:资源:动作')`（如 `nrg:meter:write`、`nrg:settlement:adjust`）。
- 路由级：`meta.permission`，与后端 `@PreAuthorize` 保持一致。
- 页面必须监听项目切换：

```ts
watch(
  () => auth.activeProjectId,
  () => {
    // 清空旧数据并重新加载
  },
)
```

## 8. 实时与数据质量

- 实时值只从 `realtime` store 获取，禁止组件内直连 WebSocket。
- 必须处理三种状态：正常 / 质量异常（`QualityTag` 或质量提示）/ 通讯中断（灰显 + 断线徽标）。
- 能耗数据一律标注质量；`INCOMPLETE` 需给出可执行提示（如“补齐读数后重算”）。

## 9. 可访问性与响应式

- 所有纯图标按钮加 `title` 与 `aria-label`。
- 主要页面在 1366×768 与 1920×1080 下不出现横向滚动。
- 交互控件不依赖颜色单独传达状态（状态同时有文字）。

## 10. 交付前自检

```powershell
cd web
npx prettier --write <改动文件>
npm run build
npm run test        # 26 文件 / 173 项全绿，不得减少
```

涉及页面改动时重建镜像并在浏览器走一遍：登录 → 目标页面 → 筛选/分页/新增/编辑 → 空态与错误态。

提交格式：`feat(web): 中文摘要` / `fix(web): 中文摘要`。
