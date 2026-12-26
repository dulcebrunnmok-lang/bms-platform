"""本地演示用网关模拟器：按 MQTT 契约上报点位数据与网关状态。

用途：本地 compose 没有真实网关时，让实时监控、组态、告警与运维页面有持续数据。
- 数据主题 {项目编码}/{网关编码}/data，每 5 秒一次；
- 状态主题 {项目编码}/{网关编码}/status，每 15 秒一次（Retain），
  连接时立即发 ONLINE，异常断线由遗嘱消息发 OFFLINE（reason=LWT）。

运行前：pip install paho-mqtt
    python simulators/simulate-gateway.py
可选环境变量：BMS_MQTT_HOST、BMS_MQTT_PORT、BMS_CERT_DIR、BMS_PROJECT_CODE、BMS_GATEWAY_CODE
"""
import json
import os
import random
import ssl
import sys
import time

import paho.mqtt.client as mqtt

HOST = os.getenv("BMS_MQTT_HOST", "127.0.0.1")
PORT = int(os.getenv("BMS_MQTT_PORT", "18883"))
CERT_DIR = os.getenv("BMS_CERT_DIR", "deploy/certs")
PROJECT_CODE = os.getenv("BMS_PROJECT_CODE", "demo")
GATEWAY_CODE = os.getenv("BMS_GATEWAY_CODE", "gw01")
USERNAME = f"{PROJECT_CODE}/{GATEWAY_CODE}"

DATA_TOPIC = f"{USERNAME}/data"
STATUS_TOPIC = f"{USERNAME}/status"
DATA_INTERVAL_S = 5
STATUS_INTERVAL_S = 15

# 模拟量 / 开关量点位：(pointId, kind, 基准值, 波动幅度)
POINTS = [
    (394740909645758464, "analog", 22.0, 1.0),    # 送风温度
    (394740909767393280, "analog", 24.0, 1.0),    # 回风温度
    (394740909876445184, "analog", 7.0, 0.5),     # 冷冻水供水温度
    (394740909989691392, "digital", 1, 0),        # 送风机运行状态
    (394740910052605952, "digital", 0, 0),        # 送风机故障
    (394740910102937600, "analog", 23.0, 0.2),    # 送风温度设定
    (394740910325235712, "analog", 85.0, 5.0),    # 有功功率
]

# 累加点位（电能表读数）：总量表 + 3 块分回路，分表增量之和等于总表增量。
# (pointId, 起始读数, 增量占比)
ACCUM_POINTS = [
    (394740910283292672, 128000.0, 1.0),    # 1# 总进线
    (1900000000000000201, 44800.0, 0.35),   # 照明插座回路
    (1900000000000000202, 57600.0, 0.45),   # 空调回路
    (1900000000000000203, 25600.0, 0.20),   # 动力回路
]

# 85 kW 平均功率折算到每 5 秒约 0.118 kWh，贴近实时监控页的功率曲线。
KWH_PER_INTERVAL = 0.118

ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"


def ulid():
    return "".join(random.choice(ALPHABET) for _ in range(26))


def envelope(kind, body):
    return {"v": 1, "mid": ulid(), "ts": int(time.time() * 1000), "type": kind, "body": body}


def status_body(state, reason=None):
    body = {
        "state": state,
        "swVer": "1.0.0-demo",
        "appliedCfgVer": 1,
        "clockOffsetMs": 0,
        "uptimeS": int(time.monotonic()),
        "cpuPct": round(random.uniform(8, 25), 1),
        "memPct": round(random.uniform(30, 45), 1),
        "diskPct": round(random.uniform(20, 30), 1),
        "backlog": 0,
        "channels": [
            {"id": 1, "state": "OK", "devOk": 1, "devFail": 0, "pollCycleMs": 480},
            {"id": 2, "state": "OK", "devOk": 1, "devFail": 0, "pollCycleMs": 620},
        ],
    }
    if reason is not None:
        body["reason"] = reason
    return body


def build_client():
    try:
        client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, client_id="sim-gw01",
                             protocol=mqtt.MQTTv5)
    except AttributeError:  # paho-mqtt 1.x
        client = mqtt.Client(client_id="sim-gw01", protocol=mqtt.MQTTv5)
    client.username_pw_set(USERNAME, "")
    client.tls_set(
        ca_certs=os.path.join(CERT_DIR, "ca.crt"),
        certfile=os.path.join(CERT_DIR, f"gw-{PROJECT_CODE}-{GATEWAY_CODE}.crt"),
        keyfile=os.path.join(CERT_DIR, f"gw-{PROJECT_CODE}-{GATEWAY_CODE}.key"),
        tls_version=ssl.PROTOCOL_TLS_CLIENT,
    )
    # Retain 的遗嘱消息：进程被强杀时平台也能看到离线。
    client.will_set(STATUS_TOPIC, json.dumps(envelope("status", status_body("OFFLINE", "LWT"))),
                    qos=1, retain=True)
    return client


def main():
    client = build_client()
    client.connect(HOST, PORT, 30)

    def on_connect(_client, _userdata, _flags, reason_code, _properties=None):
        print(f"已连接 {HOST}:{PORT}（{reason_code}），开始上报数据与状态", flush=True)
        client.publish(STATUS_TOPIC, json.dumps(envelope("status", status_body("ONLINE"))),
                       qos=1, retain=True)

    client.on_connect = on_connect
    client.loop_start()

    state = {pid: value for pid, _, value, _ in POINTS}
    accum = {pid: start for pid, start, _ in ACCUM_POINTS}
    last_status = 0.0
    try:
        while True:
            now = int(time.time() * 1000)
            pts = []
            for pid, kind, base, scale in POINTS:
                if kind == "digital":
                    val = base
                else:
                    curr = state[pid] + random.uniform(-scale, scale) * 0.3
                    curr = min(base + scale * 2, max(base - scale * 2, curr))
                    state[pid] = curr
                    val = round(curr, 2)
                pts.append([pid, now, val, 0])
            for pid, _start, share in ACCUM_POINTS:
                accum[pid] = round(accum[pid] + KWH_PER_INTERVAL * share, 2)
                pts.append([pid, now, accum[pid], 0])
            client.publish(DATA_TOPIC, json.dumps(envelope("data", {
                "cfgVer": 1, "bf": False, "pts": pts})), qos=1)

            if time.time() - last_status >= STATUS_INTERVAL_S:
                client.publish(STATUS_TOPIC, json.dumps(envelope("status", status_body("ONLINE"))),
                               qos=1, retain=True)
                last_status = time.time()
            time.sleep(DATA_INTERVAL_S)
    except KeyboardInterrupt:
        print("收到中断，发布 OFFLINE 后退出", flush=True)
        client.publish(STATUS_TOPIC, json.dumps(envelope("status", status_body("OFFLINE", "SHUTDOWN"))),
                       qos=1, retain=True)
    finally:
        time.sleep(0.3)
        client.loop_stop()
        client.disconnect()


if __name__ == "__main__":
    sys.exit(main())
