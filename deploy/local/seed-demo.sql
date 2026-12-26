-- 本地演示种子数据（幂等，可重复执行）
--
-- 目标：本地 compose 首次启动后，能耗、告警、策略、报表与 AI 页面立即有可演示的数据。
-- 只用于本地体验环境，不进入 Flyway 迁移。
--
-- 应用方式：
--   Get-Content deploy/local/seed-demo.sql |
--     docker exec -i bms-local-postgres-1 sh -c 'PGPASSWORD=$POSTGRES_PASSWORD psql -U $POSTGRES_USER -d $POSTGRES_DB -v ON_ERROR_STOP=1'
--
-- 覆盖内容：
--   1. 空间面积与 3 个演示房间（能耗排名需要多个空间）
--   2. 2 个租户与租户空间关系
--   3. 1 块总表 + 3 块分回路电表（各自绑定累加点位）、倍率历史、18 条分摊规则
--   4. 近 420 天日结算（总表与 3 块分表）与 10 个维度的日汇总（含 1 天人工修正）
--   5. 10 条告警规则、2 条通知策略、4 条告警事件
--   6. 5 个报表模板（含定时表达式）
--   7. 节假日日历、工作日日程、下班场景
--   8. 5 条 AI 能耗异常

BEGIN;

-- 1. 空间：补齐面积，新增 3 个房间 -------------------------------------------------
UPDATE space SET area_m2 = 420, usage_type = 'OFFICE' WHERE id = 394740850308939776;
UPDATE project SET gross_area_m2 = 1020 WHERE id = 1900000000000000001;

INSERT INTO space (id, project_id, parent_id, type, code, name, path, depth, sort_no, area_m2, usage_type, floor_no)
SELECT 1900000000000000102, 1900000000000000001, 394740850237636608, 'ROOM', 'B1-F1-R102', '会议室 102',
       '/394740850019532800/394740850145361920/394740850237636608/1900000000000000102/', 4, 2, 180, 'MEETING', 1
WHERE NOT EXISTS (SELECT 1 FROM space WHERE id = 1900000000000000102);

INSERT INTO space (id, project_id, parent_id, type, code, name, path, depth, sort_no, area_m2, usage_type, floor_no)
SELECT 1900000000000000103, 1900000000000000001, 394740850237636608, 'ROOM', 'B1-F1-R103', '开放办公区 103',
       '/394740850019532800/394740850145361920/394740850237636608/1900000000000000103/', 4, 3, 360, 'OFFICE', 1
WHERE NOT EXISTS (SELECT 1 FROM space WHERE id = 1900000000000000103);

INSERT INTO space (id, project_id, parent_id, type, code, name, path, depth, sort_no, area_m2, usage_type, floor_no)
SELECT 1900000000000000104, 1900000000000000001, 394740850237636608, 'ROOM', 'B1-F1-R104', '数据机房 104',
       '/394740850019532800/394740850145361920/394740850237636608/1900000000000000104/', 4, 4, 60, 'DATA_CENTER', 1
WHERE NOT EXISTS (SELECT 1 FROM space WHERE id = 1900000000000000104);

-- 2. 租户与租户空间 ---------------------------------------------------------------
INSERT INTO tenant (id, project_id, code, name, contact, area_m2)
SELECT 1906000000000000001, 1900000000000000001, 'T-RD', '研发中心', '张工 13800000001', 540
WHERE NOT EXISTS (SELECT 1 FROM tenant WHERE id = 1906000000000000001);

INSERT INTO tenant (id, project_id, code, name, contact, area_m2)
SELECT 1906000000000000002, 1900000000000000001, 'T-OPS', '运营中心', '李工 13800000002', 480
WHERE NOT EXISTS (SELECT 1 FROM tenant WHERE id = 1906000000000000002);

INSERT INTO tenant_space (tenant_id, space_id, project_id)
SELECT 1906000000000000001, 1900000000000000103, 1900000000000000001
WHERE NOT EXISTS (SELECT 1 FROM tenant_space WHERE tenant_id = 1906000000000000001 AND space_id = 1900000000000000103);

INSERT INTO tenant_space (tenant_id, space_id, project_id)
SELECT 1906000000000000001, 1900000000000000102, 1900000000000000001
WHERE NOT EXISTS (SELECT 1 FROM tenant_space WHERE tenant_id = 1906000000000000001 AND space_id = 1900000000000000102);

INSERT INTO tenant_space (tenant_id, space_id, project_id)
SELECT 1906000000000000002, 394740850308939776, 1900000000000000001
WHERE NOT EXISTS (SELECT 1 FROM tenant_space WHERE tenant_id = 1906000000000000002 AND space_id = 394740850308939776);

INSERT INTO tenant_space (tenant_id, space_id, project_id)
SELECT 1906000000000000002, 1900000000000000104, 1900000000000000001
WHERE NOT EXISTS (SELECT 1 FROM tenant_space WHERE tenant_id = 1906000000000000002 AND space_id = 1900000000000000104);

-- 3. 计量表、倍率与分摊 -----------------------------------------------------------
-- 总表 + 3 块分回路实体表，构成可演示的总分表平衡；分表各自绑定一个累加点位。
INSERT INTO point (id, project_id, code, name, equip_id, space_id, source_type, value_type, field_device_id,
                   unit, precision, enabled)
SELECT * FROM (VALUES
    (1900000000000000201::bigint, 1900000000000000001::bigint, 'EM-1-elec-energy-circuit-a-sensor',
     '照明插座回路电能', 394740910270709760::bigint, 394740850308939776::bigint, 'MANUAL', 'ACCUM',
     394741504825884672::bigint, 'kWh', 2::smallint, TRUE),
    (1900000000000000202, 1900000000000000001, 'EM-1-elec-energy-circuit-b-sensor',
     '空调回路电能', 394740910270709760, 394740850308939776, 'MANUAL', 'ACCUM',
     394741504825884672, 'kWh', 2, TRUE),
    (1900000000000000203, 1900000000000000001, 'EM-1-elec-energy-circuit-c-sensor',
     '动力回路电能', 394740910270709760, 394740850308939776, 'MANUAL', 'ACCUM',
     394741504825884672, 'kWh', 2, TRUE)
) AS v(id, project_id, code, name, equip_id, space_id, source_type, value_type, field_device_id, unit,
       precision, enabled)
WHERE NOT EXISTS (SELECT 1 FROM point WHERE point.id = v.id);

INSERT INTO meter (id, project_id, code, name, meter_kind, point_id, energy_type, unit, category_code,
                   is_billing, loss_threshold_pct, enabled, created_by)
SELECT 1905000000000000001, 1900000000000000001, 'M-EM1-TOTAL', '1# 总进线电表', 'PHYSICAL',
       394740910283292672, 'ELEC', 'kWh', NULL, TRUE, 5, TRUE, 1900000000000000002
WHERE NOT EXISTS (SELECT 1 FROM meter WHERE id = 1905000000000000001);

-- 总表不直接归属分项（分项由 3 块分表的 category_code 决定）。
UPDATE meter SET category_code = NULL WHERE id = 1905000000000000001;

INSERT INTO meter (id, project_id, code, name, meter_kind, point_id, energy_type, unit, parent_id,
                   category_code, is_billing, loss_threshold_pct, enabled, created_by)
SELECT * FROM (VALUES
    (1905000000000000002::bigint, 1900000000000000001::bigint, 'M-EM1-A', '1# 照明插座回路', 'PHYSICAL',
     1900000000000000201::bigint, 'ELEC', 'kWh', 1905000000000000001::bigint, 'A', FALSE, 5::numeric, TRUE,
     1900000000000000002::bigint),
    (1905000000000000003, 1900000000000000001, 'M-EM1-B', '1# 空调回路', 'PHYSICAL',
     1900000000000000202, 'ELEC', 'kWh', 1905000000000000001, 'B', FALSE, 5, TRUE, 1900000000000000002),
    (1905000000000000004, 1900000000000000001, 'M-EM1-C', '1# 动力回路', 'PHYSICAL',
     1900000000000000203, 'ELEC', 'kWh', 1905000000000000001, 'C', FALSE, 5, TRUE, 1900000000000000002)
) AS v(id, project_id, code, name, meter_kind, point_id, energy_type, unit, parent_id, category_code,
       is_billing, loss_threshold_pct, enabled, created_by)
WHERE NOT EXISTS (SELECT 1 FROM meter WHERE meter.id = v.id);

INSERT INTO meter_ratio_history (id, project_id, meter_id, ct_ratio, pt_ratio, multiplier,
                                 effective_from, reason, operator_id)
SELECT 1905100000000000001, 1900000000000000001, 1905000000000000001, 40, 1, 40,
       TIMESTAMPTZ '2025-01-01 00:00:00+08', '投产初始倍率（CT 40/5）', 1900000000000000002
WHERE NOT EXISTS (SELECT 1 FROM meter_ratio_history WHERE id = 1905100000000000001);

-- 分摊规则挂在 3 块分表上：每块表分别按空间 4 份、租户 2 份全额分摊。
-- 分项维度直接使用分表的 category_code，因此不需要 CATEGORY 规则。
DELETE FROM meter_allocation WHERE project_id = 1900000000000000001
    AND meter_id = 1905000000000000001;

INSERT INTO meter_allocation (id, project_id, meter_id, target_kind, target_id, coefficient, effective_from)
SELECT * FROM (VALUES
    (1905210000000000001, 1900000000000000001, 1905000000000000002, 'SPACE', '394740850308939776', 0.25, TIMESTAMPTZ '2025-01-01 00:00:00+08'),
    (1905210000000000002, 1900000000000000001, 1905000000000000002, 'SPACE', '1900000000000000102', 0.20, TIMESTAMPTZ '2025-01-01 00:00:00+08'),
    (1905210000000000003, 1900000000000000001, 1905000000000000002, 'SPACE', '1900000000000000103', 0.35, TIMESTAMPTZ '2025-01-01 00:00:00+08'),
    (1905210000000000004, 1900000000000000001, 1905000000000000002, 'SPACE', '1900000000000000104', 0.20, TIMESTAMPTZ '2025-01-01 00:00:00+08'),
    (1905210000000000005, 1900000000000000001, 1905000000000000002, 'TENANT', '1906000000000000001', 0.60, TIMESTAMPTZ '2025-01-01 00:00:00+08'),
    (1905210000000000006, 1900000000000000001, 1905000000000000002, 'TENANT', '1906000000000000002', 0.40, TIMESTAMPTZ '2025-01-01 00:00:00+08'),
    (1905210000000000007, 1900000000000000001, 1905000000000000003, 'SPACE', '394740850308939776', 0.25, TIMESTAMPTZ '2025-01-01 00:00:00+08'),
    (1905210000000000008, 1900000000000000001, 1905000000000000003, 'SPACE', '1900000000000000102', 0.20, TIMESTAMPTZ '2025-01-01 00:00:00+08'),
    (1905210000000000009, 1900000000000000001, 1905000000000000003, 'SPACE', '1900000000000000103', 0.35, TIMESTAMPTZ '2025-01-01 00:00:00+08'),
    (1905210000000000010, 1900000000000000001, 1905000000000000003, 'SPACE', '1900000000000000104', 0.20, TIMESTAMPTZ '2025-01-01 00:00:00+08'),
    (1905210000000000011, 1900000000000000001, 1905000000000000003, 'TENANT', '1906000000000000001', 0.60, TIMESTAMPTZ '2025-01-01 00:00:00+08'),
    (1905210000000000012, 1900000000000000001, 1905000000000000003, 'TENANT', '1906000000000000002', 0.40, TIMESTAMPTZ '2025-01-01 00:00:00+08'),
    (1905210000000000013, 1900000000000000001, 1905000000000000004, 'SPACE', '394740850308939776', 0.25, TIMESTAMPTZ '2025-01-01 00:00:00+08'),
    (1905210000000000014, 1900000000000000001, 1905000000000000004, 'SPACE', '1900000000000000102', 0.20, TIMESTAMPTZ '2025-01-01 00:00:00+08'),
    (1905210000000000015, 1900000000000000001, 1905000000000000004, 'SPACE', '1900000000000000103', 0.35, TIMESTAMPTZ '2025-01-01 00:00:00+08'),
    (1905210000000000016, 1900000000000000001, 1905000000000000004, 'SPACE', '1900000000000000104', 0.20, TIMESTAMPTZ '2025-01-01 00:00:00+08'),
    (1905210000000000017, 1900000000000000001, 1905000000000000004, 'TENANT', '1906000000000000001', 0.60, TIMESTAMPTZ '2025-01-01 00:00:00+08'),
    (1905210000000000018, 1900000000000000001, 1905000000000000004, 'TENANT', '1906000000000000002', 0.40, TIMESTAMPTZ '2025-01-01 00:00:00+08')
) AS v(id, project_id, meter_id, target_kind, target_id, coefficient, effective_from)
WHERE NOT EXISTS (SELECT 1 FROM meter_allocation WHERE meter_allocation.id = v.id);

-- 碳排放因子（全国电网平均，2025 / 2026 年）。
INSERT INTO carbon_factor (id, project_id, energy_type, grid_region, year, factor, unit, source)
SELECT 1905300000000002025, NULL, 'ELEC', NULL, 2025, 0.5703, 'kgCO2/kWh', '生态环境部 2022 年全国电网平均排放因子'
WHERE NOT EXISTS (SELECT 1 FROM carbon_factor WHERE project_id IS NULL AND energy_type = 'ELEC' AND grid_region IS NULL AND year = 2025);

INSERT INTO carbon_factor (id, project_id, energy_type, grid_region, year, factor, unit, source)
SELECT 1905300000000002026, NULL, 'ELEC', NULL, 2026, 0.5703, 'kgCO2/kWh', '生态环境部 2022 年全国电网平均排放因子'
WHERE NOT EXISTS (SELECT 1 FROM carbon_factor WHERE project_id IS NULL AND energy_type = 'ELEC' AND grid_region IS NULL AND year = 2026);

-- 4. 近 420 天日结算与维度汇总 -----------------------------------------------------
-- 用量：工作日高、周末低，叠加季节波动；第 23 天为估算，10 天前为人工修正。
CREATE TEMP TABLE seed_day ON COMMIT DROP AS
SELECT d::date AS stat_date,
       round((900
              + 140 * sin(extract(doy FROM d) * 0.25)
              + CASE WHEN extract(isodow FROM d) >= 6 THEN -320 ELSE 120 END)::numeric, 2) AS usage,
       CASE WHEN (CURRENT_DATE - d::date) = 10 THEN 'MANUAL'
            WHEN extract(day FROM d)::int % 23 = 0 THEN 'ESTIMATED'
            ELSE 'COMPLETE' END AS quality
FROM generate_series(CURRENT_DATE - INTERVAL '419 days', CURRENT_DATE - INTERVAL '1 day', INTERVAL '1 day') AS d;

INSERT INTO energy_settlement_daily (id, project_id, meter_id, stat_date, usage, quality, valid_ratio,
                                     trace, calc_version, adjusted, original_usage, adjust_reason,
                                     adjusted_by, adjusted_at)
SELECT 1901000000000000000 + (stat_date - DATE '2025-01-01') * 10,
       1900000000000000001, 1905000000000000001, stat_date, usage, quality,
       CASE WHEN quality = 'COMPLETE' THEN 1 ELSE 0.94 END,
       jsonb_build_object('source', 'seed', 'ratio', 40, 'samples', 288),
       1,
       quality = 'MANUAL',
       CASE WHEN quality = 'MANUAL' THEN usage + 15 ELSE NULL END,
       CASE WHEN quality = 'MANUAL' THEN '抄表核对：补录换表前后的差值' ELSE NULL END,
       CASE WHEN quality = 'MANUAL' THEN 1900000000000000002 ELSE NULL END,
       CASE WHEN quality = 'MANUAL' THEN now() - INTERVAL '9 days' ELSE NULL END
FROM seed_day
ON CONFLICT (meter_id, stat_date) DO NOTHING;

-- 3 块分表：总量按 35% / 45% / 20% 拆分，与分表的 category_code 对应，总分表平衡损耗为 0。
INSERT INTO energy_settlement_daily (id, project_id, meter_id, stat_date, usage, quality, valid_ratio,
                                     trace, calc_version, adjusted)
SELECT 1901100000000000000 + (s.stat_date - DATE '2025-01-01') * 10 + v.idx,
       1900000000000000001, v.meter_id, s.stat_date, round(s.usage * v.share, 4),
       CASE WHEN s.quality = 'MANUAL' THEN 'COMPLETE' ELSE s.quality END,
       CASE WHEN s.quality = 'COMPLETE' THEN 1 ELSE 0.94 END,
       jsonb_build_object('source', 'seed', 'ratio', 40, 'samples', 288),
       1, FALSE
FROM seed_day s
JOIN (VALUES
    (1, 1905000000000000002::bigint, 0.35::numeric),
    (2, 1905000000000000003, 0.45),
    (3, 1905000000000000004, 0.20)
) AS v(idx, meter_id, share) ON TRUE
ON CONFLICT (meter_id, stat_date) DO NOTHING;

-- 10 个维度：PROJECT 1 + CATEGORY 3 + SPACE 4 + TENANT 2。
INSERT INTO energy_summary_daily (id, project_id, stat_date, dim_kind, dim_id, energy_type, usage,
                                  carbon_kg, quality, factor_year, factor_stale)
SELECT 1902000000000000000 + (s.stat_date - DATE '2025-01-01') * 10 + v.idx,
       1900000000000000001, s.stat_date, v.dim_kind, v.dim_id, 'ELEC',
       round(s.usage * v.coefficient, 4),
       round(s.usage * v.coefficient * 0.5703, 4),
       s.quality, extract(year FROM s.stat_date)::int, FALSE
FROM seed_day s
JOIN (VALUES
    (0, 'PROJECT',  '1900000000000000001', 1.00),
    (1, 'CATEGORY', 'A', 0.35),
    (2, 'CATEGORY', 'B', 0.45),
    (3, 'CATEGORY', 'C', 0.20),
    (4, 'SPACE', '394740850308939776', 0.25),
    (5, 'SPACE', '1900000000000000102', 0.20),
    (6, 'SPACE', '1900000000000000103', 0.35),
    (7, 'SPACE', '1900000000000000104', 0.20),
    (8, 'TENANT', '1906000000000000001', 0.60),
    (9, 'TENANT', '1906000000000000002', 0.40)
) AS v(idx, dim_kind, dim_id, coefficient) ON TRUE
ON CONFLICT (project_id, stat_date, dim_kind, dim_id, energy_type) DO NOTHING;

-- 5. 通知策略与告警规则 -----------------------------------------------------------
INSERT INTO alarm_notify_policy (id, project_id, name, channels, escalate_after_minutes, enabled, created_by)
SELECT 1907000000000000001, 1900000000000000001, '运维值班通知',
       '[{"kind":"IN_APP","targets":[]},{"kind":"SMS","targets":["13800000000"]}]'::jsonb, 30, TRUE,
       1900000000000000002
WHERE NOT EXISTS (SELECT 1 FROM alarm_notify_policy WHERE id = 1907000000000000001);

INSERT INTO alarm_notify_policy (id, project_id, name, channels, escalate_after_minutes, enabled, created_by)
SELECT 1907000000000000002, 1900000000000000001, '严重告警升级',
       '[{"kind":"IN_APP","targets":[]},{"kind":"WECOM","targets":[]},{"kind":"DINGTALK","targets":[]}]'::jsonb,
       15, TRUE, 1900000000000000002
WHERE NOT EXISTS (SELECT 1 FROM alarm_notify_policy WHERE id = 1907000000000000002);

INSERT INTO alarm_rule (id, project_id, name, scope_kind, point_id, selector, rule_type, params, level,
                        notify_policy_id, enabled, created_by)
SELECT * FROM (VALUES
    (1907100000000000001, 1900000000000000001, 'AHU-1 送风温度过高', 'POINT', 394740909645758464::bigint, NULL::jsonb,
     'HIGH', '{"high":28,"deadband":0.5,"durationS":300}'::jsonb, 2, 1907000000000000001::bigint, TRUE, 1900000000000000002::bigint),
    (1907100000000000002, 1900000000000000001, 'AHU-1 送风温度过低', 'POINT', 394740909645758464, NULL,
     'LOW', '{"low":12,"deadband":0.5,"durationS":300}', 2, 1907000000000000001, TRUE, 1900000000000000002),
    (1907100000000000003, 1900000000000000001, '冷冻水供水温度过高', 'POINT', 394740909876445184, NULL,
     'HIGH', '{"high":12,"deadband":0.3,"durationS":120}', 3, 1907000000000000002, TRUE, 1900000000000000002),
    (1907100000000000004, 1900000000000000001, 'AHU-1 送风机组故障', 'POINT', 394740910052605952, NULL,
     'STATE', '{"stateValue":1}', 1, 1907000000000000002, TRUE, 1900000000000000002),
    (1907100000000000005, 1900000000000000001, 'AHU-1 采集通信中断', 'POINT', 394740909989691392, NULL,
     'COMM', '{"commTimeoutS":180}', 3, 1907000000000000001, TRUE, 1900000000000000002),
    (1907100000000000006, 1900000000000000001, '总进线有功功率过高', 'POINT', 394740910325235712, NULL,
     'HIGH', '{"high":110,"deadband":5,"durationS":60}', 3, 1907000000000000001, TRUE, 1900000000000000002),
    (1907100000000000007, 1900000000000000001, 'AHU-1 回风温度过高', 'POINT', 394740909767393280, NULL,
     'HIGH', '{"high":30,"deadband":0.5,"durationS":300}', 3, 1907000000000000001, TRUE, 1900000000000000002),
    (1907100000000000008, 1900000000000000001, '送风温度变化过快', 'POINT', 394740909645758464, NULL,
     'ROC', '{"rocThreshold":2,"rocWindowS":600}', 4, 1907000000000000001, TRUE, 1900000000000000002),
    (1907100000000000009, 1900000000000000001, '所有送风温度设定越界（语义选择）', 'SELECTOR', NULL,
     '{"markers":["supply","air","temp","sp"]}', 'HIGH', '{"high":26,"deadband":0.5}', 4,
     1907000000000000001, TRUE, 1900000000000000002),
    (1907100000000000010, 1900000000000000001, '所有设备故障信号（语义选择）', 'SELECTOR', NULL,
     '{"markers":["fault","sensor"]}', 'STATE', '{"stateValue":1}', 1, 1907000000000000002, TRUE,
     1900000000000000002)
) AS v(id, project_id, name, scope_kind, point_id, selector, rule_type, params, level, notify_policy_id,
       enabled, created_by)
WHERE NOT EXISTS (SELECT 1 FROM alarm_rule WHERE alarm_rule.id = v.id);

-- 告警事件：1 条未确认、1 条已确认、1 条已恢复、1 条已关闭，供列表与历史页演示。
INSERT INTO alarm_event (id, project_id, rule_id, point_id, equip_id, space_id, gateway_id, level, status,
                         trigger_value, triggered_at, cleared_at, acked_at, acked_by, closed_at, closed_by,
                         occurrence_count, source, rule_name, point_name, notify_policy_id, ack_note)
SELECT * FROM (VALUES
    (1907200000000000001, 1900000000000000001, 1907100000000000001::bigint, 394740909645758464::bigint,
     394740909599621120::bigint, 394740850308939776::bigint, 394741350169313280::bigint, 2::smallint,
     'ACTIVE_UNACK', 29.6::double precision, now() - INTERVAL '2 hours', NULL::timestamptz, NULL::timestamptz,
     NULL::bigint, NULL::timestamptz, NULL::bigint, 3, 'RULE', 'AHU-1 送风温度过高', '送风温度',
     1907000000000000001::bigint, NULL::varchar),
    (1907200000000000002, 1900000000000000001, 1907100000000000003, 394740909876445184, 394740909599621120,
     394740850308939776, 394741350169313280, 3, 'ACTIVE_ACK', 12.4, now() - INTERVAL '26 hours', NULL,
     now() - INTERVAL '24 hours', 1900000000000000002, NULL, NULL, 1, 'RULE', '冷冻水供水温度过高',
     '冷冻水供水温度', 1907000000000000002, '已通知空调班组现场检查'),
    (1907200000000000003, 1900000000000000001, 1907100000000000004, 394740910052605952, 394740909599621120,
     394740850308939776, 394741350169313280, 1, 'CLEARED_UNACK', 1, now() - INTERVAL '3 days',
     now() - INTERVAL '68 hours', NULL, NULL, NULL, NULL, 1, 'RULE', 'AHU-1 送风机组故障', '送风机故障',
     1907000000000000002, NULL),
    (1907200000000000004, 1900000000000000001, 1907100000000000008, 394740909645758464, 394740909599621120,
     394740850308939776, 394741350169313280, 4, 'CLOSED', 2.8, now() - INTERVAL '6 days',
     now() - INTERVAL '6 days' + INTERVAL '40 minutes', now() - INTERVAL '6 days' + INTERVAL '20 minutes',
     1900000000000000002, now() - INTERVAL '6 days' + INTERVAL '50 minutes', 1900000000000000002, 1, 'RULE',
     '送风温度变化过快', '送风温度', 1907000000000000001, '阀位波动导致，已调整 PID 参数')
) AS v(id, project_id, rule_id, point_id, equip_id, space_id, gateway_id, level, status, trigger_value,
       triggered_at, cleared_at, acked_at, acked_by, closed_at, closed_by, occurrence_count, source,
       rule_name, point_name, notify_policy_id, ack_note)
WHERE NOT EXISTS (SELECT 1 FROM alarm_event WHERE alarm_event.id = v.id);

-- 6. 报表模板（与内置模板同名，避免“初始化内置模板”重复创建） ---------------------
INSERT INTO report_template (id, project_id, name, kind, cron_expr, enabled, params, created_by)
SELECT * FROM (VALUES
    (1908000000000000001, 1900000000000000001, '能耗日报', 'ENERGY_DAILY', '0 10 6 * * *', TRUE, '{}'::jsonb, 1900000000000000002::bigint),
    (1908000000000000002, 1900000000000000001, '能耗月报', 'ENERGY_MONTHLY', '0 0 7 1 * *', TRUE, '{}', 1900000000000000002),
    (1908000000000000003, 1900000000000000001, '能耗年报', 'ENERGY_YEARLY', NULL, TRUE, '{}', 1900000000000000002),
    (1908000000000000004, 1900000000000000001, '告警统计', 'ALARM_STAT', '0 0 8 * * MON', TRUE, '{}', 1900000000000000002),
    (1908000000000000005, 1900000000000000001, '运行时长日报', 'RUNTIME_DURATION', '0 30 8 * * *', TRUE, '{}', 1900000000000000002)
) AS v(id, project_id, name, kind, cron_expr, enabled, params, created_by)
WHERE NOT EXISTS (SELECT 1 FROM report_template WHERE report_template.id = v.id);

-- 7. 节假日日历、工作日日程、下班场景 ---------------------------------------------
INSERT INTO calendar (id, project_id, name, holidays, created_by)
SELECT 1909000000000000001, 1900000000000000001, '中国法定节假日 2026',
       '[{"date":"2026-01-01","name":"元旦"},{"date":"2026-02-16","name":"春节"},{"date":"2026-02-17","name":"春节"},
         {"date":"2026-02-18","name":"春节"},{"date":"2026-02-19","name":"春节"},{"date":"2026-02-20","name":"春节"},
         {"date":"2026-04-06","name":"清明节"},{"date":"2026-05-01","name":"劳动节"},{"date":"2026-06-19","name":"端午节"},
         {"date":"2026-09-25","name":"中秋节"},{"date":"2026-10-01","name":"国庆节"},{"date":"2026-10-02","name":"国庆节"}]'::jsonb,
       1900000000000000002
WHERE NOT EXISTS (SELECT 1 FROM calendar WHERE id = 1909000000000000001);

INSERT INTO schedule (id, project_id, name, calendar_id, enabled, slots, exceptions, created_by)
SELECT 1909100000000000001, 1900000000000000001, '工作日空调启停', 1909000000000000001, TRUE,
       '[{"daysOfWeek":[1,2,3,4,5],"time":"08:00","actions":[{"pointId":394740910102937600,"value":24}]},
         {"daysOfWeek":[1,2,3,4,5],"time":"18:30","actions":[{"pointId":394740910102937600,"value":28}]}]'::jsonb,
       '[]'::jsonb, 1900000000000000002
WHERE NOT EXISTS (SELECT 1 FROM schedule WHERE id = 1909100000000000001);

INSERT INTO scene (id, project_id, name, enabled, interval_s, failure_strategy, actions, created_by)
SELECT 1909200000000000001, 1900000000000000001, '下班一键调高送风温度', TRUE, 2, 'STOP',
       '[{"pointId":394740910102937600,"value":28}]'::jsonb, 1900000000000000002
WHERE NOT EXISTS (SELECT 1 FROM scene WHERE id = 1909200000000000001);

-- 8. AI 能耗异常（analytics-service 未启动时也有可演示的检测结果） ------------------
INSERT INTO ai_anomaly (id, project_id, meter_id, at, expected_usage, actual_usage, score, reason, feedback,
                        feedback_by, feedback_note, feedback_at)
SELECT * FROM (VALUES
    (1910000000000000001, 1900000000000000001, '1905000000000000001', now() - INTERVAL '1 day' - INTERVAL '6 hours',
     48.0::numeric, 96.4::numeric, 0.92::numeric, 'NIGHT_NOT_OFF', 'NONE', NULL::bigint, NULL::varchar, NULL::timestamptz),
    (1910000000000000002, 1900000000000000001, '1905000000000000001', now() - INTERVAL '4 days' - INTERVAL '14 hours',
     820.0, 1130.5, 0.86, 'USAGE_SPIKE', 'CONFIRMED', 1900000000000000002::bigint, '当天临时加班，已确认',
     now() - INTERVAL '3 days'),
    (1910000000000000003, 1900000000000000001, '1905000000000000001', now() - INTERVAL '8 days' - INTERVAL '2 hours',
     42.0, 78.2, 0.74, 'NIGHT_NOT_OFF', 'FALSE_POSITIVE', 1900000000000000002, '夜间运维调试导致',
     now() - INTERVAL '7 days'),
    (1910000000000000004, 1900000000000000001, '1905000000000000001', now() - INTERVAL '13 days' - INTERVAL '20 hours',
     780.0, 1180.0, 0.88, 'USAGE_SPIKE', 'NONE', NULL, NULL, NULL),
    (1910000000000000005, 1900000000000000001, '1905000000000000001', now() - INTERVAL '21 days' - INTERVAL '5 hours',
     46.0, 88.8, 0.81, 'NIGHT_NOT_OFF', 'NONE', NULL, NULL, NULL)
) AS v(id, project_id, meter_id, at, expected_usage, actual_usage, score, reason, feedback, feedback_by,
       feedback_note, feedback_at)
WHERE NOT EXISTS (SELECT 1 FROM ai_anomaly WHERE ai_anomaly.id = v.id);

-- 9. 能耗费率（费率与账单页面出账用） -------------------------------------------
INSERT INTO energy_tariff (id, project_id, energy_type, price, currency, effective_from, note, created_by)
SELECT 1911000000000000001, 1900000000000000001, 'ELEC', 0.7800, 'CNY',
       TIMESTAMPTZ '2025-01-01 00:00:00+08', '园区一般工商业电价（演示）', 1900000000000000002
WHERE NOT EXISTS (SELECT 1 FROM energy_tariff WHERE id = 1911000000000000001);

INSERT INTO energy_tariff (id, project_id, energy_type, price, currency, effective_from, note, created_by)
SELECT 1911000000000000002, 1900000000000000001, 'WATER', 4.2000, 'CNY',
       TIMESTAMPTZ '2025-01-01 00:00:00+08', '自来水单价（演示）', 1900000000000000002
WHERE NOT EXISTS (SELECT 1 FROM energy_tariff WHERE id = 1911000000000000002);

COMMIT;
