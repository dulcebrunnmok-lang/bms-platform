/** 发起控制前需要展示的点位信息。 */
export interface ControlPointInfo {
  id: string
  name: string
  unit?: string | null
  /** 点位值类型：ANALOG / DIGITAL / ENUM / ACCUM。 */
  valueType: string
  /** 所属通道协议：BACNET_IP / MODBUS_TCP / MODBUS_RTU 等；未知时为空。 */
  protocol?: string | null
  /** 当前值（页面实时值，用于预填和“当前值 → 目标值”展示）。 */
  currentValue?: number | boolean | null
}
