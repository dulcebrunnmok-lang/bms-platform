# 参与贡献

感谢你有兴趣改进本项目。这是一个实验性质的开源项目，代码与文档同等重要，请先读规则再动手。

## 开始之前

1. 读 [AGENTS.md](AGENTS.md)：命令、硬性规则、完成定义。
2. 读 [docs/ai-collaboration.md](docs/ai-collaboration.md)：上手流程、任务描述模板、常见坑。
3. 读 [.trae/rules/project_rules.md](.trae/rules/project_rules.md) 与 [.trae/rules/web_standards.md](.trae/rules/web_standards.md)：强制规则与前端页面标准。
4. 用 Trae / 任意 AI 助手时，这些文件会被自动作为上下文；请让 AI 遵守它们。

## 提议改动

- 小修复：直接提 PR。
- 新功能或重构：先开 Issue 说明目标、范围与验收标准，避免重复劳动。
- 架构级改动（新增中间件、改模块边界、改契约风格）：先在 Issue 中讨论，得到维护者确认后再动手。

## 分支与提交

```bash
git checkout -b feat/energy-export
git add -A
git commit -m "feat(web): 能耗总览增加 CSV 导出"
git push -u origin feat/energy-export
```

- 提交信息：中文 Conventional Commits（`feat|fix|docs|refactor|test|chore` + 范围 + 摘要）。
- 一个 PR 只做一件事，不混入无关格式化改动。

## 自测要求

```powershell
# 前端
cd web
npm run lint
npm run build
npm run test        # 26 文件 / 173 项，不得减少

# 后端
./gradlew build     # 含 ArchUnit 架构检查
```

改页面请重建镜像并在浏览器实际走一遍；改接口必须先改 `contracts/`。

## 安全

- 不在代码、文档、提交信息中写入真实凭据。
- 发现安全问题请按 [SECURITY.md](SECURITY.md) 私下报告，不要公开 Issue。

## 许可证

提交即表示你同意以 [MIT License](LICENSE) 授权你的贡献。
