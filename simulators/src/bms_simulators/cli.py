"""模拟器命令行：生成配置文件、运行 BACnet/IP 与 Modbus TCP 模拟器。"""

from __future__ import annotations

import argparse
import asyncio
import logging

from .bacnet import BacnetDeviceServer
from .config import SimulatorConfig, generate_config
from .modbus import ModbusSlave, ModbusTcpServer


def _parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(prog="bms-sim", description="BMS 设备模拟器（T20）")
    sub = parser.add_subparsers(dest="command", required=True)

    generate = sub.add_parser("generate", help="按总点数生成配置文件")
    generate.add_argument("--total-points", type=int, default=50_000)
    generate.add_argument("--devices", type=int, default=50)
    generate.add_argument("--out", default="simulator-config.json")

    run = sub.add_parser("run", help="按配置文件启动全部模拟器")
    run.add_argument("--config", default="simulator-config.json")
    run.add_argument("--log-level", default="INFO")

    bacnet = sub.add_parser("run-bacnet", help="只启动配置文件中的一台 BACnet 设备")
    bacnet.add_argument("--config", default="simulator-config.json")
    bacnet.add_argument("--index", type=int, default=0)
    bacnet.add_argument("--port", type=int, default=None)

    modbus = sub.add_parser("run-modbus", help="只启动配置文件中的一个 Modbus 从站")
    modbus.add_argument("--config", default="simulator-config.json")
    modbus.add_argument("--index", type=int, default=0)
    modbus.add_argument("--port", type=int, default=None)
    return parser


async def _run_all(config: SimulatorConfig) -> None:
    servers: list[object] = []
    for device in config.bacnet:
        server = BacnetDeviceServer(device)
        await server.start()
        servers.append(server)
        logging.info("BACnet 设备 %s 已启动，对象数 %d", device.device_instance, server.object_count())
    for modbus in config.modbus:
        slave = ModbusSlave(modbus)
        server = ModbusTcpServer(slave)
        await server.start()
        servers.append(server)
        logging.info("Modbus 从站 %s 已启动，端口 %d", modbus.name, server.address[1])
    try:
        await asyncio.Event().wait()
    finally:
        for server in servers:
            await server.close()  # type: ignore[attr-defined]


def main(argv: list[str] | None = None) -> int:
    args = _parser().parse_args(argv)
    logging.basicConfig(level=getattr(logging, getattr(args, "log_level", "INFO").upper(), logging.INFO),
                        format="%(asctime)s %(levelname)s %(name)s %(message)s")
    if args.command == "generate":
        config = generate_config(args.total_points, args.devices)
        config.save(args.out)
        total_objects = sum(device.object_count for device in config.bacnet)
        print(f"已生成 {args.out}：{len(config.bacnet)} 台 BACnet 设备，共 {total_objects} 个对象")
        return 0
    config = SimulatorConfig.load(args.config)
    if args.command == "run":
        asyncio.run(_run_all(config))
        return 0
    if args.command == "run-bacnet":
        device = config.bacnet[args.index]
        if args.port is not None:
            device.bind_port = args.port
        asyncio.run(BacnetDeviceServer(device).serve_forever())
        return 0
    modbus_config = config.modbus[args.index]
    if args.port is not None:
        modbus_config.bind_port = args.port
    asyncio.run(ModbusTcpServer(ModbusSlave(modbus_config)).serve_forever())
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
