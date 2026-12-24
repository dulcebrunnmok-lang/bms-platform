/** 质量码解码（domain-model 7.3）：16 位位掩码，0 表示正常。 */
const QUALITY_FLAGS: { bit: number; label: string }[] = [
  { bit: 0x0001, label: '数据过期' },
  { bit: 0x0002, label: '通讯失败' },
  { bit: 0x0004, label: '超出有效范围' },
  { bit: 0x0008, label: '补传数据' },
  { bit: 0x0010, label: '估算数据' },
  { bit: 0x0020, label: '人工数据' },
  { bit: 0x0040, label: '设备故障' },
  { bit: 0x0080, label: '手动覆盖' },
  { bit: 0x0100, label: '配置错误' },
]

export interface QualityInfo {
  good: boolean
  label: string
}

export function decodeQuality(quality: number): QualityInfo {
  if (quality === 0) {
    return { good: true, label: '正常' }
  }
  const labels = QUALITY_FLAGS.filter((flag) => (quality & flag.bit) !== 0).map((flag) => flag.label)
  return {
    good: false,
    label: labels.length > 0 ? labels.join('、') : `异常（0x${quality.toString(16)}）`,
  }
}
