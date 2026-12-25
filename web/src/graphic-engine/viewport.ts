/**
 * 画布缩放与平移（纯函数，便于单测）。
 *
 * <p>画布坐标到屏幕坐标的变换为 {@code screen = offset + content * scale}，
 * 缩放时固定鼠标位置下的内容点，避免“缩放跑偏”。
 */

export interface Viewport {
  scale: number
  offsetX: number
  offsetY: number
}

export const MIN_SCALE = 0.2

export const MAX_SCALE = 8

export const DEFAULT_VIEWPORT: Viewport = { scale: 1, offsetX: 0, offsetY: 0 }

export function clampScale(scale: number): number {
  if (!Number.isFinite(scale)) {
    return 1
  }
  return Math.min(MAX_SCALE, Math.max(MIN_SCALE, scale))
}

/** 初始视图：内容完整可见并居中，不放大超过 100%。 */
export function fitViewport(
  contentWidth: number,
  contentHeight: number,
  viewWidth: number,
  viewHeight: number,
  padding = 16,
): Viewport {
  if (
    contentWidth <= 0 ||
    contentHeight <= 0 ||
    viewWidth <= 0 ||
    viewHeight <= 0 ||
    !Number.isFinite(contentWidth) ||
    !Number.isFinite(contentHeight) ||
    !Number.isFinite(viewWidth) ||
    !Number.isFinite(viewHeight)
  ) {
    return { ...DEFAULT_VIEWPORT }
  }
  const availableWidth = Math.max(1, viewWidth - padding * 2)
  const availableHeight = Math.max(1, viewHeight - padding * 2)
  const scale = clampScale(
    Math.min(availableWidth / contentWidth, availableHeight / contentHeight, 1),
  )
  return {
    scale,
    offsetX: (viewWidth - contentWidth * scale) / 2,
    offsetY: (viewHeight - contentHeight * scale) / 2,
  }
}

export function panViewport(viewport: Viewport, dx: number, dy: number): Viewport {
  if (!Number.isFinite(dx) || !Number.isFinite(dy)) {
    return viewport
  }
  return {
    scale: viewport.scale,
    offsetX: viewport.offsetX + dx,
    offsetY: viewport.offsetY + dy,
  }
}

/** 以屏幕坐标 (anchorX, anchorY) 为锚点缩放到 nextScale。 */
export function zoomAt(
  viewport: Viewport,
  nextScale: number,
  anchorX: number,
  anchorY: number,
): Viewport {
  const scale = clampScale(nextScale)
  if (scale === viewport.scale) {
    return viewport
  }
  if (!Number.isFinite(anchorX) || !Number.isFinite(anchorY)) {
    return { ...viewport, scale }
  }
  const contentX = (anchorX - viewport.offsetX) / viewport.scale
  const contentY = (anchorY - viewport.offsetY) / viewport.scale
  return {
    scale,
    offsetX: anchorX - contentX * scale,
    offsetY: anchorY - contentY * scale,
  }
}

/** 滚轮增量 → 缩放倍率；每格滚动约 1.16 倍，向上下滚动对称。 */
export function wheelZoomFactor(deltaY: number): number {
  if (!Number.isFinite(deltaY) || deltaY === 0) {
    return 1
  }
  const factor = Math.exp(-deltaY * 0.0015)
  return Math.min(2, Math.max(0.5, factor))
}

export function viewportTransform(viewport: Viewport): string {
  return `translate(${viewport.offsetX} ${viewport.offsetY}) scale(${viewport.scale})`
}
