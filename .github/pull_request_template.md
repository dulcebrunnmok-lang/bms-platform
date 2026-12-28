## 变更说明

<!-- 这个 PR 做了什么，为什么需要 -->

## 变更范围

<!-- 涉及的模块/目录，例如 web/src/modules/energy、platform-server/.../energy -->

- 

## 自测情况

- [ ] 前端：`cd web && npm run build`
- [ ] 前端：`cd web && npm run test`（26 文件 / 173 项，不得减少）
- [ ] 前端：`cd web && npm run lint`
- [ ] 后端：`./gradlew build`（含 ArchUnit）
- [ ] 契约：修改 `contracts/` 后已重新生成类型并通过 `npm run validate`
- [ ] 页面/接口已在本地实际验证（说明验证步骤）

## 影响面

<!-- 是否影响已有页面、接口兼容性、数据库迁移、权限码；无影响请写“无” -->

- 

## 检查项

- [ ] 未提交任何真实凭据（密码 / Token / 证书 / 客户数据）
- [ ] 未修改已发布的 Flyway 迁移脚本，仅新增
- [ ] 未删除或跳过已有测试，未修改测试期望来“通过”
- [ ] 提交信息为中文 Conventional Commits（如 `feat(web): 增加能耗导出`）
- [ ] 已阅读并遵守 `AGENTS.md` 与 `.trae/rules/`
