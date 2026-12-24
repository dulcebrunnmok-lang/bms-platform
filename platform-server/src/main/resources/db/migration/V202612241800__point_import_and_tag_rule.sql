-- M02 点位批量导入与标签推荐（T15）：导入批次 + 标签名称推荐规则。
--
-- 说明：
-- 1. 两阶段导入：第一阶段把 Excel 逐行校验结果与可导入的行暂存在 point_import_batch，
--    返回一次性 import_token；第二阶段提交时才写入 point（contracts/openapi/assets.yaml）。
-- 2. 暂存行以 JSONB 保存（已经过校验的 PointUpsert 结构），令牌 30 分钟过期。
-- 3. tag_name_rule 是全局字典（project_id 为空表示内置），已加入 bms.tenant.ignored-tables，
--    由 SQL 显式过滤 project_id（内置 + 本项目自定义），domain-model 3.6。

CREATE TABLE point_import_batch (
    id            BIGINT       PRIMARY KEY,
    project_id    BIGINT       NOT NULL,
    import_token  VARCHAR(64)  NOT NULL,
    file_name     VARCHAR(256),
    total         INT          NOT NULL DEFAULT 0,
    valid_count   INT          NOT NULL DEFAULT 0,
    invalid_count INT          NOT NULL DEFAULT 0,
    errors        JSONB,
    rows          JSONB,
    status        VARCHAR(16)  NOT NULL DEFAULT 'VALIDATED',
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by    BIGINT,
    expires_at    TIMESTAMPTZ  NOT NULL
);
CREATE UNIQUE INDEX ux_point_import_batch_token ON point_import_batch (import_token);
CREATE INDEX ix_point_import_batch_project ON point_import_batch (project_id, created_at);

CREATE TABLE tag_name_rule (
    id         BIGINT       PRIMARY KEY,
    project_id BIGINT,
    pattern    VARCHAR(256) NOT NULL,
    markers    VARCHAR(64)[] NOT NULL,
    confidence NUMERIC(3, 2) NOT NULL DEFAULT 1.0
);
CREATE INDEX ix_tag_name_rule_project ON tag_name_rule (project_id);

-- 内置推荐规则（domain-model 3.6 示例 + 常用点位命名）
INSERT INTO tag_name_rule (id, project_id, pattern, markers, confidence) VALUES
    (6001, NULL, '(?i)(SAT|送风温度|supply.?air.?temp)', '{supply,air,temp,sensor}', 0.95),
    (6002, NULL, '(?i)(RAT|回风温度|return.?air.?temp)', '{return,air,temp,sensor}', 0.95),
    (6003, NULL, '(?i)(送风温度设定|SAT.?SP|supply.?air.?temp.?set)', '{supply,air,temp,sp}', 0.90),
    (6004, NULL, '(?i)(室内温度|房间温度|zone.?air.?temp|room.?temp)', '{zone,air,temp,sensor}', 0.90),
    (6005, NULL, '(?i)(湿度|humidity)', '{humidity,sensor}', 0.85),
    (6006, NULL, '(?i)(CO2|二氧化碳)', '{co2,sensor}', 0.90),
    (6007, NULL, '(?i)(PM2\.5|pm25)', '{pm25,sensor}', 0.90),
    (6008, NULL, '(?i)(有功电能|电度|kWh|active.?energy)', '{elec,energy,active,total,sensor}', 0.95),
    (6009, NULL, '(?i)(有功功率|kW|active.?power)', '{elec,power,active,sensor}', 0.90),
    (6010, NULL, '(?i)(电流|current)', '{elec,current,sensor}', 0.85),
    (6011, NULL, '(?i)(电压|voltage)', '{elec,voltage,sensor}', 0.85),
    (6012, NULL, '(?i)(运行状态|run.?status|running)', '{run,sensor}', 0.90),
    (6013, NULL, '(?i)(故障|fault|alarm)', '{fault,sensor}', 0.90),
    (6014, NULL, '(?i)(冷冻水供水温度|CHWST|chilled.?water.?supply.?temp)', '{supply,chilled,water,temp,sensor}', 0.95),
    (6015, NULL, '(?i)(冷冻水回水温度|CHWRT|chilled.?water.?return.?temp)', '{return,chilled,water,temp,sensor}', 0.95),
    (6016, NULL, '(?i)(冷却水供水温度|CWS)', '{supply,condenser,water,temp,sensor}', 0.90),
    (6017, NULL, '(?i)(流量|flow)', '{flow,sensor}', 0.85),
    (6018, NULL, '(?i)(压力|pressure)', '{pressure,sensor}', 0.85),
    (6019, NULL, '(?i)(频率|frequency|Hz)', '{freq,sensor}', 0.80),
    (6020, NULL, '(?i)(阀位|开度|position|damper)', '{position,sensor}', 0.85),
    (6021, NULL, '(?i)(启停|开关|command|cmd)', '{cmd}', 0.80),
    (6022, NULL, '(?i)(设定|setpoint|sp)', '{sp}', 0.75);
