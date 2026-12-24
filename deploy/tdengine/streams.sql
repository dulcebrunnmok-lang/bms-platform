-- 降采样流计算（任务 T05；依据 domain-model.md 10.3、10.4）
-- 由 deploy/scripts/init-tdengine.sh 在超级表创建之后执行；全部使用 IF NOT EXISTS，可重复执行。
--
-- 约定：
--   1. WATERMARK 5 分钟：允许 5 分钟内的迟到数据进入窗口（10.4）。
--   2. 只统计“参与统计”的质量码：排除 STALE(1)、COMM_FAIL(2)、OUT_OF_RANGE(4)、
--      DEVICE_FAULT(64)、CONFIG_ERROR(256)，对应 domain-model.md 7.3。
--   3. 开关量 st_digital_15m/_1h 的 last 与 changes 需要跨窗口差分，
--      TDengine 流函数不支持，一期改由应用任务计算（T24/T62）；此处只建模拟量与累计量的流。
--   4. 流结果写入同名降采样超级表，按 tbname + 项目/点位标签分区，子表自动创建。

-- 模拟量：1 分钟
CREATE STREAM IF NOT EXISTS bms_agg.s_analog_1m WATERMARK 5m TRIGGER WINDOW_CLOSE
INTO bms_agg.st_analog_1m AS
SELECT _wstart AS ts,
       AVG(val) AS avg_val,
       MIN(val) AS min_val,
       MAX(val) AS max_val,
       FIRST(val) AS first_val,
       LAST(val) AS last_val,
       COUNT(*) AS cnt
FROM bms_raw.st_analog
WHERE (q & 1) = 0 AND (q & 2) = 0 AND (q & 4) = 0 AND (q & 64) = 0 AND (q & 256) = 0
PARTITION BY tbname, project_id, point_id
INTERVAL(1m);

-- 模拟量：15 分钟
CREATE STREAM IF NOT EXISTS bms_agg.s_analog_15m WATERMARK 5m TRIGGER WINDOW_CLOSE
INTO bms_agg.st_analog_15m AS
SELECT _wstart AS ts,
       AVG(val) AS avg_val,
       MIN(val) AS min_val,
       MAX(val) AS max_val,
       FIRST(val) AS first_val,
       LAST(val) AS last_val,
       COUNT(*) AS cnt
FROM bms_raw.st_analog
WHERE (q & 1) = 0 AND (q & 2) = 0 AND (q & 4) = 0 AND (q & 64) = 0 AND (q & 256) = 0
PARTITION BY tbname, project_id, point_id
INTERVAL(15m);

-- 模拟量：1 小时
CREATE STREAM IF NOT EXISTS bms_agg.s_analog_1h WATERMARK 5m TRIGGER WINDOW_CLOSE
INTO bms_agg.st_analog_1h AS
SELECT _wstart AS ts,
       AVG(val) AS avg_val,
       MIN(val) AS min_val,
       MAX(val) AS max_val,
       FIRST(val) AS first_val,
       LAST(val) AS last_val,
       COUNT(*) AS cnt
FROM bms_raw.st_analog
WHERE (q & 1) = 0 AND (q & 2) = 0 AND (q & 4) = 0 AND (q & 64) = 0 AND (q & 256) = 0
PARTITION BY tbname, project_id, point_id
INTERVAL(1h);

-- 累计量：15 分钟
CREATE STREAM IF NOT EXISTS bms_agg.s_accum_15m WATERMARK 5m TRIGGER WINDOW_CLOSE
INTO bms_agg.st_accum_15m AS
SELECT _wstart AS ts,
       FIRST(val) AS first_val,
       LAST(val) AS last_val,
       MIN(val) AS min_val,
       MAX(val) AS max_val,
       COUNT(*) AS cnt
FROM bms_raw.st_accum
WHERE (q & 1) = 0 AND (q & 2) = 0 AND (q & 4) = 0 AND (q & 64) = 0 AND (q & 256) = 0
PARTITION BY tbname, project_id, point_id
INTERVAL(15m);

-- 累计量：1 小时
CREATE STREAM IF NOT EXISTS bms_agg.s_accum_1h WATERMARK 5m TRIGGER WINDOW_CLOSE
INTO bms_agg.st_accum_1h AS
SELECT _wstart AS ts,
       FIRST(val) AS first_val,
       LAST(val) AS last_val,
       MIN(val) AS min_val,
       MAX(val) AS max_val,
       COUNT(*) AS cnt
FROM bms_raw.st_accum
WHERE (q & 1) = 0 AND (q & 2) = 0 AND (q & 4) = 0 AND (q & 64) = 0 AND (q & 256) = 0
PARTITION BY tbname, project_id, point_id
INTERVAL(1h);
