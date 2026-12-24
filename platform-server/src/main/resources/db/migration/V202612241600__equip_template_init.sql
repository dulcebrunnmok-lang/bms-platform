-- M02 设备模板初始化（T13）：内置模板 + 期望点位清单。
--
-- 说明：
-- 1. equip_template 是全局字典（project_id 为空表示系统内置），已加入 bms.tenant.ignored-tables，
--    由 SQL 显式过滤 project_id。
-- 2. point_specs 结构由 contracts/schemas/equip_template.point_specs.schema.json 约束（domain-model 3.6）。
-- 3. semantic_key 必须符合 domain-model 3.5 的固定顺序，模板生成的点位直接以标签拆分后重算，
--    因此这里的所有键都已是规范顺序。

CREATE TABLE equip_template (
    id          BIGINT       PRIMARY KEY,
    project_id  BIGINT,
    equip_type  VARCHAR(32)  NOT NULL,
    name        VARCHAR(128) NOT NULL,
    markers     VARCHAR(64)[],
    point_specs JSONB        NOT NULL,
    version     INT          NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX ux_equip_template_name ON equip_template (COALESCE(project_id, 0), equip_type, name);
CREATE INDEX ix_equip_template_project ON equip_template (project_id);

INSERT INTO equip_template (id, project_id, equip_type, name, markers, point_specs) VALUES
(5001, NULL, 'ahu', '定风量空调箱（标准）', '{ahu}', '[
  {"semanticKey":"supply-air-temp-sensor","valueType":"ANALOG","unit":"degC","required":true,"writable":false,"displayName":"送风温度","precision":1},
  {"semanticKey":"return-air-temp-sensor","valueType":"ANALOG","unit":"degC","required":true,"writable":false,"displayName":"回风温度","precision":1},
  {"semanticKey":"supply-chilled-water-temp-sensor","valueType":"ANALOG","unit":"degC","required":false,"writable":false,"displayName":"冷冻水供水温度","precision":1},
  {"semanticKey":"supply-air-run-sensor","valueType":"DIGITAL","required":true,"writable":false,"displayName":"送风机运行状态","enumMap":{"0":"停止","1":"运行"}},
  {"semanticKey":"supply-air-fault-sensor","valueType":"DIGITAL","required":true,"writable":false,"displayName":"送风机故障","enumMap":{"0":"正常","1":"故障"}},
  {"semanticKey":"supply-air-temp-sp","valueType":"ANALOG","unit":"degC","required":false,"writable":true,"displayName":"送风温度设定","precision":1}
]'::jsonb),
(5002, NULL, 'doas', '新风机组（标准）', '{doas}', '[
  {"semanticKey":"outside-air-temp-sensor","valueType":"ANALOG","unit":"degC","required":true,"writable":false,"displayName":"室外温度","precision":1},
  {"semanticKey":"supply-air-temp-sensor","valueType":"ANALOG","unit":"degC","required":true,"writable":false,"displayName":"送风温度","precision":1},
  {"semanticKey":"supply-air-run-sensor","valueType":"DIGITAL","required":true,"writable":false,"displayName":"送风机运行状态","enumMap":{"0":"停止","1":"运行"}},
  {"semanticKey":"supply-air-fault-sensor","valueType":"DIGITAL","required":true,"writable":false,"displayName":"送风机故障","enumMap":{"0":"正常","1":"故障"}},
  {"semanticKey":"supply-air-temp-sp","valueType":"ANALOG","unit":"degC","required":false,"writable":true,"displayName":"送风温度设定","precision":1}
]'::jsonb),
(5003, NULL, 'fcu', '风机盘管（标准）', '{fcu}', '[
  {"semanticKey":"zone-air-temp-sensor","valueType":"ANALOG","unit":"degC","required":true,"writable":false,"displayName":"房间温度","precision":1},
  {"semanticKey":"zone-air-mode-sensor","valueType":"ENUM","required":false,"writable":false,"displayName":"运行模式","enumMap":{"0":"停止","1":"制冷","2":"制热","3":"通风"}},
  {"semanticKey":"supply-air-run-sensor","valueType":"DIGITAL","required":true,"writable":false,"displayName":"风机运行状态","enumMap":{"0":"停止","1":"运行"}},
  {"semanticKey":"supply-air-fault-sensor","valueType":"DIGITAL","required":false,"writable":false,"displayName":"风机故障","enumMap":{"0":"正常","1":"故障"}},
  {"semanticKey":"zone-air-temp-sp","valueType":"ANALOG","unit":"degC","required":false,"writable":true,"displayName":"房间温度设定","precision":1}
]'::jsonb),
(5004, NULL, 'chiller', '离心式冷机（标准）', '{chiller}', '[
  {"semanticKey":"supply-chilled-water-temp-sensor","valueType":"ANALOG","unit":"degC","required":true,"writable":false,"displayName":"冷冻水供水温度","precision":1},
  {"semanticKey":"return-chilled-water-temp-sensor","valueType":"ANALOG","unit":"degC","required":true,"writable":false,"displayName":"冷冻水回水温度","precision":1},
  {"semanticKey":"supply-chilled-water-flow-sensor","valueType":"ANALOG","unit":"m3h","required":false,"writable":false,"displayName":"冷冻水流量","precision":1},
  {"semanticKey":"elec-power-active-total-sensor","valueType":"ANALOG","unit":"kW","required":false,"writable":false,"displayName":"有功功率","precision":1},
  {"semanticKey":"run-sensor","valueType":"DIGITAL","required":true,"writable":false,"displayName":"运行状态","enumMap":{"0":"停止","1":"运行"}},
  {"semanticKey":"fault-sensor","valueType":"DIGITAL","required":true,"writable":false,"displayName":"故障","enumMap":{"0":"正常","1":"故障"}},
  {"semanticKey":"supply-chilled-water-temp-sp","valueType":"ANALOG","unit":"degC","required":false,"writable":true,"displayName":"冷冻水供水温度设定","precision":1}
]'::jsonb),
(5005, NULL, 'coolingTower', '冷却塔（标准）', '{coolingTower}', '[
  {"semanticKey":"supply-condenser-water-temp-sensor","valueType":"ANALOG","unit":"degC","required":true,"writable":false,"displayName":"冷却水出水温度","precision":1},
  {"semanticKey":"return-condenser-water-temp-sensor","valueType":"ANALOG","unit":"degC","required":false,"writable":false,"displayName":"冷却水回水温度","precision":1},
  {"semanticKey":"supply-air-run-sensor","valueType":"DIGITAL","required":true,"writable":false,"displayName":"风机运行状态","enumMap":{"0":"停止","1":"运行"}},
  {"semanticKey":"supply-air-fault-sensor","valueType":"DIGITAL","required":true,"writable":false,"displayName":"风机故障","enumMap":{"0":"正常","1":"故障"}}
]'::jsonb),
(5006, NULL, 'pump', '冷冻水泵（标准）', '{pump}', '[
  {"semanticKey":"supply-chilled-water-flow-sensor","valueType":"ANALOG","unit":"m3h","required":false,"writable":false,"displayName":"流量","precision":1},
  {"semanticKey":"supply-chilled-water-pressure-sensor","valueType":"ANALOG","unit":"kPa","required":false,"writable":false,"displayName":"供水压力","precision":1},
  {"semanticKey":"run-sensor","valueType":"DIGITAL","required":true,"writable":false,"displayName":"运行状态","enumMap":{"0":"停止","1":"运行"}},
  {"semanticKey":"fault-sensor","valueType":"DIGITAL","required":true,"writable":false,"displayName":"故障","enumMap":{"0":"正常","1":"故障"}}
]'::jsonb),
(5007, NULL, 'meter', '电表（标准）', '{meter}', '[
  {"semanticKey":"elec-energy-active-total-sensor","valueType":"ACCUM","unit":"kWh","required":true,"writable":false,"displayName":"正向有功总电能","precision":2},
  {"semanticKey":"elec-power-active-total-sensor","valueType":"ANALOG","unit":"kW","required":false,"writable":false,"displayName":"有功功率","precision":1}
]'::jsonb);
