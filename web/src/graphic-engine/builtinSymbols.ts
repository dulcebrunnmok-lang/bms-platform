import type { SymbolDefinition } from '@/api/graphics'

/**
 * 内置图元库（前端随包下发）。
 *
 * <p>服务端的 symbol 表只有项目自定义图元，内置图元在历史任务里没有落库，
 * 导致新项目打开组态编辑器时图元库为空、只能摆文本框。这里用 100×100 的
 * viewBox 画一套常用暖通/自控图元，渲染规则与 {@link prepareSymbol} 一致：
 * 取内部标记后按图元宽高缩放，因此绘制时只需保证构图居中、留白 8px 左右。
 */
export const BUILTIN_SYMBOLS: SymbolDefinition[] = [
  {
    id: 'builtin-ahu',
    code: 'ahu',
    name: '组合式空调箱',
    category: '设备',
    svg: '<svg viewBox="0 0 100 100"><rect x="8" y="28" width="84" height="44" rx="4" fill="#f8fafc" stroke="#334155" stroke-width="2.5"/><line x1="36" y1="28" x2="36" y2="72" stroke="#334155" stroke-width="2"/><line x1="64" y1="28" x2="64" y2="72" stroke="#334155" stroke-width="2"/><circle cx="22" cy="50" r="9" fill="none" stroke="#334155" stroke-width="2.5"/><path d="M22 41v18M13 50h18" stroke="#334155" stroke-width="2"/><path d="M42 44h16l-4 5h12l-4 5h12" fill="none" stroke="#0ea5e9" stroke-width="2.5"/><path d="M72 58v14M81 58v14" stroke="#0ea5e9" stroke-width="3"/></svg>',
  },
  {
    id: 'builtin-fcu',
    code: 'fcu',
    name: '风机盘管',
    category: '设备',
    svg: '<svg viewBox="0 0 100 100"><rect x="10" y="30" width="80" height="40" rx="6" fill="#f8fafc" stroke="#334155" stroke-width="2.5"/><circle cx="34" cy="50" r="11" fill="none" stroke="#334155" stroke-width="2.5"/><path d="M34 39v22M23 50h22M26 42l16 16M42 42 26 58" stroke="#334155" stroke-width="1.6"/><path d="M58 38h20M58 45h20M58 52h20M58 59h20" stroke="#0ea5e9" stroke-width="2.4"/></svg>',
  },
  {
    id: 'builtin-chiller',
    code: 'chiller',
    name: '冷水机组',
    category: '设备',
    svg: '<svg viewBox="0 0 100 100"><rect x="8" y="26" width="84" height="48" rx="4" fill="#f8fafc" stroke="#334155" stroke-width="2.5"/><circle cx="28" cy="50" r="9" fill="none" stroke="#334155" stroke-width="2.2"/><circle cx="50" cy="50" r="9" fill="none" stroke="#334155" stroke-width="2.2"/><rect x="66" y="40" width="16" height="20" fill="#e0f2fe" stroke="#0ea5e9" stroke-width="2"/></svg>',
  },
  {
    id: 'builtin-boiler',
    code: 'boiler',
    name: '锅炉',
    category: '设备',
    svg: '<svg viewBox="0 0 100 100"><rect x="16" y="22" width="68" height="56" rx="8" fill="#f8fafc" stroke="#334155" stroke-width="2.5"/><path d="M50 34c8 8 12 12 12 19a12 12 0 0 1-24 0c0-7 4-11 12-19z" fill="#fde68a" stroke="#f59e0b" stroke-width="2.2"/><line x1="30" y1="70" x2="70" y2="70" stroke="#334155" stroke-width="2"/></svg>',
  },
  {
    id: 'builtin-cooling-tower',
    code: 'cooling-tower',
    name: '冷却塔',
    category: '设备',
    svg: '<svg viewBox="0 0 100 100"><path d="M30 24h40l12 54H18z" fill="#f8fafc" stroke="#334155" stroke-width="2.5"/><circle cx="50" cy="20" r="8" fill="none" stroke="#334155" stroke-width="2.2"/><path d="M50 12v-4M42 16l-3-3M58 16l3-3" stroke="#334155" stroke-width="2"/><path d="M30 40h40M26 56h48" stroke="#cbd5e1" stroke-width="2"/></svg>',
  },
  {
    id: 'builtin-heat-exchanger',
    code: 'heat-exchanger',
    name: '换热器',
    category: '设备',
    svg: '<svg viewBox="0 0 100 100"><rect x="14" y="26" width="72" height="48" rx="6" fill="#f8fafc" stroke="#334155" stroke-width="2.5"/><path d="M24 38v24l10-24v24l10-24v24l10-24v24l10-24v24" fill="none" stroke="#0ea5e9" stroke-width="2"/></svg>',
  },
  {
    id: 'builtin-tank',
    code: 'tank',
    name: '水箱',
    category: '设备',
    svg: '<svg viewBox="0 0 100 100"><path d="M24 26h52v50a6 6 0 0 1-6 6H30a6 6 0 0 1-6-6z" fill="#f8fafc" stroke="#334155" stroke-width="2.5"/><path d="M28 56h44v18a4 4 0 0 1-4 4H32a4 4 0 0 1-4-4z" fill="#bae6fd"/><path d="M24 56h52" stroke="#0ea5e9" stroke-width="2"/><line x1="50" y1="14" x2="50" y2="26" stroke="#334155" stroke-width="2.5"/></svg>',
  },
  {
    id: 'builtin-filter',
    code: 'filter',
    name: '过滤器',
    category: '设备',
    svg: '<svg viewBox="0 0 100 100"><rect x="18" y="24" width="64" height="52" rx="4" fill="#f8fafc" stroke="#334155" stroke-width="2.5"/><path d="M26 64l16-28M38 68l16-28M50 68l16-28M62 68l8-14" stroke="#94a3b8" stroke-width="2"/></svg>',
  },
  {
    id: 'builtin-humidifier',
    code: 'humidifier',
    name: '加湿器',
    category: '设备',
    svg: '<svg viewBox="0 0 100 100"><rect x="16" y="34" width="68" height="40" rx="6" fill="#f8fafc" stroke="#334155" stroke-width="2.5"/><path d="M50 44c5 6 7 9 7 12a7 7 0 0 1-14 0c0-3 2-6 7-12z" fill="#bae6fd" stroke="#0ea5e9" stroke-width="2"/><path d="M28 84h44" stroke="#0ea5e9" stroke-width="2" stroke-dasharray="4 3"/></svg>',
  },
  {
    id: 'builtin-electric-heater',
    code: 'electric-heater',
    name: '电加热器',
    category: '设备',
    svg: '<svg viewBox="0 0 100 100"><rect x="12" y="36" width="76" height="28" rx="4" fill="#f8fafc" stroke="#334155" stroke-width="2.5"/><path d="M24 50h8l4-10 6 20 6-20 6 20 6-20 6 20 4-10h6" fill="none" stroke="#f97316" stroke-width="2.2"/></svg>',
  },
  {
    id: 'builtin-fan',
    code: 'fan',
    name: '风机',
    category: '风机水泵',
    svg: '<svg viewBox="0 0 100 100"><circle cx="50" cy="50" r="34" fill="none" stroke="#334155" stroke-width="2.5"/><path d="M50 50c0-16 4-26 12-26s12 10 2 18" fill="#e2e8f0" stroke="#334155" stroke-width="2.2"/><path d="M50 50c14 8 20 18 12 28s-18 2-12-16" fill="#e2e8f0" stroke="#334155" stroke-width="2.2"/><path d="M50 50c-14-8-20-16-12-26s18 0 12 14" fill="#e2e8f0" stroke="#334155" stroke-width="2.2"/><circle cx="50" cy="50" r="4" fill="#334155"/></svg>',
  },
  {
    id: 'builtin-pump',
    code: 'pump',
    name: '水泵',
    category: '风机水泵',
    svg: '<svg viewBox="0 0 100 100"><circle cx="50" cy="52" r="26" fill="#f8fafc" stroke="#334155" stroke-width="2.5"/><path d="M50 34 68 64H32z" fill="#e2e8f0" stroke="#334155" stroke-width="2"/><line x1="50" y1="14" x2="50" y2="34" stroke="#334155" stroke-width="2.5"/><line x1="15" y1="52" x2="24" y2="52" stroke="#334155" stroke-width="3"/><line x1="76" y1="52" x2="85" y2="52" stroke="#334155" stroke-width="3"/></svg>',
  },
  {
    id: 'builtin-valve',
    code: 'valve',
    name: '调节阀',
    category: '阀门管路',
    svg: '<svg viewBox="0 0 100 100"><path d="M20 34v32l28-16z" fill="#f8fafc" stroke="#334155" stroke-width="2.5"/><path d="M80 34v32L52 50z" fill="#f8fafc" stroke="#334155" stroke-width="2.5"/><line x1="50" y1="34" x2="50" y2="14" stroke="#334155" stroke-width="2.5"/><rect x="38" y="6" width="24" height="10" rx="3" fill="#e2e8f0" stroke="#334155" stroke-width="2.2"/></svg>',
  },
  {
    id: 'builtin-damper',
    code: 'damper',
    name: '风阀',
    category: '阀门管路',
    svg: '<svg viewBox="0 0 100 100"><rect x="12" y="30" width="76" height="40" rx="3" fill="#f8fafc" stroke="#334155" stroke-width="2.5"/><path d="M12 70 88 30" stroke="#334155" stroke-width="2.5"/><circle cx="50" cy="50" r="4" fill="#334155"/></svg>',
  },
  {
    id: 'builtin-duct',
    code: 'duct',
    name: '风管',
    category: '阀门管路',
    svg: '<svg viewBox="0 0 100 100"><path d="M8 36h84M8 64h84" stroke="#334155" stroke-width="3"/><path d="M8 36v28M92 36v28" stroke="#334155" stroke-width="2"/></svg>',
  },
  {
    id: 'builtin-pipe',
    code: 'pipe',
    name: '水管',
    category: '阀门管路',
    svg: '<svg viewBox="0 0 100 100"><rect x="8" y="44" width="84" height="12" fill="#e0f2fe" stroke="#0ea5e9" stroke-width="2"/><path d="M12 50h76" stroke="#0ea5e9" stroke-width="1.5" stroke-dasharray="6 4"/></svg>',
  },
  {
    id: 'builtin-arrow',
    code: 'arrow',
    name: '流向箭头',
    category: '阀门管路',
    svg: '<svg viewBox="0 0 100 100"><path d="M12 50h52" stroke="#0ea5e9" stroke-width="4"/><path d="M64 36l24 14-24 14z" fill="#0ea5e9"/></svg>',
  },
  {
    id: 'builtin-sensor-temp',
    code: 'sensor-temp',
    name: '温度传感器',
    category: '传感器',
    svg: '<svg viewBox="0 0 100 100"><path d="M50 16a8 8 0 0 0-8 8v28a14 14 0 1 0 16 0V24a8 8 0 0 0-8-8z" fill="#f8fafc" stroke="#334155" stroke-width="2.5"/><line x1="50" y1="34" x2="50" y2="60" stroke="#ef4444" stroke-width="3"/><circle cx="50" cy="70" r="7" fill="#ef4444"/></svg>',
  },
  {
    id: 'builtin-sensor-humidity',
    code: 'sensor-humidity',
    name: '湿度传感器',
    category: '传感器',
    svg: '<svg viewBox="0 0 100 100"><path d="M50 16c14 18 22 28 22 38a22 22 0 0 1-44 0c0-10 8-20 22-38z" fill="#e0f2fe" stroke="#334155" stroke-width="2.5"/><path d="M40 60a10 10 0 0 0 10 10" fill="none" stroke="#0ea5e9" stroke-width="2"/></svg>',
  },
  {
    id: 'builtin-sensor-pressure',
    code: 'sensor-pressure',
    name: '压力传感器',
    category: '传感器',
    svg: '<svg viewBox="0 0 100 100"><circle cx="50" cy="54" r="28" fill="#f8fafc" stroke="#334155" stroke-width="2.5"/><path d="M50 54 66 38" stroke="#ef4444" stroke-width="3"/><circle cx="50" cy="54" r="3.5" fill="#334155"/><path d="M28 62a24 24 0 0 1 2-20" fill="none" stroke="#94a3b8" stroke-width="2"/></svg>',
  },
  {
    id: 'builtin-sensor-co2',
    code: 'sensor-co2',
    name: 'CO₂ 传感器',
    category: '传感器',
    svg: '<svg viewBox="0 0 100 100"><circle cx="50" cy="50" r="30" fill="#f8fafc" stroke="#334155" stroke-width="2.5"/><text x="50" y="59" text-anchor="middle" font-family="Arial, sans-serif" font-size="22" fill="#334155">CO₂</text></svg>',
  },
  {
    id: 'builtin-sensor-flow',
    code: 'sensor-flow',
    name: '流量计',
    category: '传感器',
    svg: '<svg viewBox="0 0 100 100"><circle cx="50" cy="50" r="28" fill="#f8fafc" stroke="#334155" stroke-width="2.5"/><path d="M32 50h28" stroke="#0ea5e9" stroke-width="3"/><path d="M56 42l10 8-10 8z" fill="#0ea5e9"/></svg>',
  },
  {
    id: 'builtin-meter-power',
    code: 'meter-power',
    name: '电表',
    category: '仪表',
    svg: '<svg viewBox="0 0 100 100"><rect x="16" y="18" width="68" height="64" rx="6" fill="#f8fafc" stroke="#334155" stroke-width="2.5"/><path d="M54 28 38 54h12l-4 18 18-26H52z" fill="#facc15" stroke="#f59e0b" stroke-width="2"/></svg>',
  },
  {
    id: 'builtin-meter-water',
    code: 'meter-water',
    name: '水表',
    category: '仪表',
    svg: '<svg viewBox="0 0 100 100"><circle cx="50" cy="52" r="28" fill="#f8fafc" stroke="#334155" stroke-width="2.5"/><path d="M50 40v14h10" stroke="#0ea5e9" stroke-width="2.5"/><path d="M28 84h44" stroke="#334155" stroke-width="2"/></svg>',
  },
  {
    id: 'builtin-indicator',
    code: 'indicator',
    name: '状态指示灯',
    category: '仪表',
    svg: '<svg viewBox="0 0 100 100"><circle cx="50" cy="50" r="28" fill="#dcfce7" stroke="#16a34a" stroke-width="3"/><path d="M38 50l9 9 16-18" fill="none" stroke="#16a34a" stroke-width="4"/></svg>',
  },
]

/** 合并内置图元与项目图元：同 code 以服务端（项目自定义）为准。 */
export function mergeSymbols(list: SymbolDefinition[]): SymbolDefinition[] {
  const codes = new Set(list.map((item) => item.code))
  return [...BUILTIN_SYMBOLS.filter((item) => !codes.has(item.code)), ...list]
}
