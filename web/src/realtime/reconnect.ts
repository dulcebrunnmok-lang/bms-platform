/** 重连退避（api-design.md 5.4）：1s、2s、4s……最长 30s，叠加随机抖动。 */
export const RECONNECT_BASE_MS = 1000

export const RECONNECT_MAX_MS = 30_000

/**
 * @param attempt 第几次重连，从 0 开始
 * @param random  0~1 的随机源，便于测试注入
 */
export function nextReconnectDelay(attempt: number, random: () => number = Math.random): number {
  const exponential = Math.min(RECONNECT_MAX_MS, RECONNECT_BASE_MS * 2 ** Math.max(0, attempt))
  const jitter = 0.8 + random() * 0.4
  return Math.min(RECONNECT_MAX_MS, Math.round(exponential * jitter))
}
