-- TDengine 3.3.x 初始化脚本（任务 T03）
-- 依据：domain-model 第 10 节（时序存储设计）
-- 可重复执行：全部使用 IF NOT EXISTS，重复执行不会报错、不会覆盖已有数据。
-- 执行方式：bash deploy/scripts/init-tdengine.sh
--
-- 说明：
--   1. 一期所有项目共用 bms_raw / bms_agg，通过 project_id 标签区分（10.1）。
--   2. 原始数据子表 t_{point_id} 由写入时自动建表生成，不在此脚本创建（10.2）。
--   3. 降采样列名使用 xxx_val 后缀，语义等同 10.3 中的 avg / min / max / first / last，
--      避免与 TDengine 聚合函数关键字冲突。
--   4. 流计算（WATERMARK 5 分钟）属于 T05 的输出，本脚本只建超级表。

-- ---------------------------------------------------------------------------
-- 10.1 数据库划分
-- bms_raw：原始数据，保留 730 天，毫秒精度，文件分片周期 10 天
-- bms_agg：降采样与能耗小时用量，永久保留（使用 TDengine 支持的最大保留期）
-- ---------------------------------------------------------------------------
CREATE DATABASE IF NOT EXISTS bms_raw PRECISION 'ms' KEEP 730 DURATION 10;
CREATE DATABASE IF NOT EXISTS bms_agg PRECISION 'ms' KEEP 365000 DURATION 10;

-- ---------------------------------------------------------------------------
-- 10.2 原始数据超级表
-- 列：ts 设备侧时间、val 值、q 质量码、rts 平台接收时间
-- 标签：project_id、point_id、gateway_id（只放不变化的字段）
-- ---------------------------------------------------------------------------
CREATE STABLE IF NOT EXISTS bms_raw.st_analog (
    ts TIMESTAMP,
    val DOUBLE,
    q SMALLINT,
    rts TIMESTAMP
) TAGS (
    project_id BIGINT,
    point_id BIGINT,
    gateway_id BIGINT
);

CREATE STABLE IF NOT EXISTS bms_raw.st_digital (
    ts TIMESTAMP,
    val INT,
    q SMALLINT,
    rts TIMESTAMP
) TAGS (
    project_id BIGINT,
    point_id BIGINT,
    gateway_id BIGINT
);

CREATE STABLE IF NOT EXISTS bms_raw.st_accum (
    ts TIMESTAMP,
    val DOUBLE,
    q SMALLINT,
    rts TIMESTAMP
) TAGS (
    project_id BIGINT,
    point_id BIGINT,
    gateway_id BIGINT
);

-- ---------------------------------------------------------------------------
-- 10.3 降采样超级表（模拟量：1 分钟 / 15 分钟 / 1 小时，流计算写入）
-- ---------------------------------------------------------------------------
CREATE STABLE IF NOT EXISTS bms_agg.st_analog_1m (
    ts TIMESTAMP,
    avg_val DOUBLE,
    min_val DOUBLE,
    max_val DOUBLE,
    first_val DOUBLE,
    last_val DOUBLE,
    cnt BIGINT
) TAGS (
    project_id BIGINT,
    point_id BIGINT
);

CREATE STABLE IF NOT EXISTS bms_agg.st_analog_15m (
    ts TIMESTAMP,
    avg_val DOUBLE,
    min_val DOUBLE,
    max_val DOUBLE,
    first_val DOUBLE,
    last_val DOUBLE,
    cnt BIGINT
) TAGS (
    project_id BIGINT,
    point_id BIGINT
);

CREATE STABLE IF NOT EXISTS bms_agg.st_analog_1h (
    ts TIMESTAMP,
    avg_val DOUBLE,
    min_val DOUBLE,
    max_val DOUBLE,
    first_val DOUBLE,
    last_val DOUBLE,
    cnt BIGINT
) TAGS (
    project_id BIGINT,
    point_id BIGINT
);

-- 10.3 按项目时区自然日聚合，由应用定时任务基于 _1h 计算（修订 A2），不建流
CREATE STABLE IF NOT EXISTS bms_agg.st_analog_1d (
    ts TIMESTAMP,
    avg_val DOUBLE,
    min_val DOUBLE,
    max_val DOUBLE,
    first_val DOUBLE,
    last_val DOUBLE,
    cnt BIGINT
) TAGS (
    project_id BIGINT,
    point_id BIGINT
);

-- 10.3 开关量：一期只生成 last 与 changes；on_ratio（运行时长）由应用计算
CREATE STABLE IF NOT EXISTS bms_agg.st_digital_15m (
    ts TIMESTAMP,
    last_val INT,
    changes INT
) TAGS (
    project_id BIGINT,
    point_id BIGINT
);

CREATE STABLE IF NOT EXISTS bms_agg.st_digital_1h (
    ts TIMESTAMP,
    last_val INT,
    changes INT
) TAGS (
    project_id BIGINT,
    point_id BIGINT
);

-- 10.3 累计量
CREATE STABLE IF NOT EXISTS bms_agg.st_accum_15m (
    ts TIMESTAMP,
    first_val DOUBLE,
    last_val DOUBLE,
    min_val DOUBLE,
    max_val DOUBLE,
    cnt BIGINT
) TAGS (
    project_id BIGINT,
    point_id BIGINT
);

CREATE STABLE IF NOT EXISTS bms_agg.st_accum_1h (
    ts TIMESTAMP,
    first_val DOUBLE,
    last_val DOUBLE,
    min_val DOUBLE,
    max_val DOUBLE,
    cnt BIGINT
) TAGS (
    project_id BIGINT,
    point_id BIGINT
);

-- 10.3 单表小时能耗用量，由 M08 计算后写入；标签为 project_id、meter_id
CREATE STABLE IF NOT EXISTS bms_agg.st_energy_1h (
    ts TIMESTAMP,
    usage DOUBLE,
    q SMALLINT
) TAGS (
    project_id BIGINT,
    meter_id BIGINT
);
