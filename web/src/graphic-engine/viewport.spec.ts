import { describe, expect, it } from 'vitest'

import {
  MAX_SCALE,
  MIN_SCALE,
  fitViewport,
  panViewport,
  viewportTransform,
  wheelZoomFactor,
  zoomAt,
} from './viewport'

describe('graphic viewport', () => {
  it('fitViewport_whenContentLargerThanView_shouldScaleDownAndCenter', () => {
    const viewport = fitViewport(2000, 1000, 1000, 1000, 0)
    expect(viewport.scale).toBe(0.5)
    expect(viewport.offsetX).toBe(0)
    expect(viewport.offsetY).toBe(250)
  })

  it('fitViewport_whenContentSmallerThanView_shouldNotUpscale', () => {
    const viewport = fitViewport(200, 100, 1000, 1000)
    expect(viewport.scale).toBe(1)
    expect(viewport.offsetX).toBe(400)
    expect(viewport.offsetY).toBe(450)
  })

  it('fitViewport_whenSizeInvalid_shouldFallbackToDefault', () => {
    expect(fitViewport(0, 100, 800, 600)).toEqual({ scale: 1, offsetX: 0, offsetY: 0 })
  })

  it('zoomAt_shouldKeepAnchorPointFixed', () => {
    const before = { scale: 1, offsetX: 0, offsetY: 0 }
    const after = zoomAt(before, 2, 100, 100)
    // 屏幕点 100,100 在缩放前后应指向同一内容点
    const contentXBefore = (100 - before.offsetX) / before.scale
    const contentXAfter = (100 - after.offsetX) / after.scale
    expect(contentXAfter).toBeCloseTo(contentXBefore)
    expect(after.scale).toBe(2)
  })

  it('zoomAt_whenScaleOutOfRange_shouldClamp', () => {
    expect(zoomAt({ scale: 1, offsetX: 0, offsetY: 0 }, 100, 0, 0).scale).toBe(MAX_SCALE)
    expect(zoomAt({ scale: 1, offsetX: 0, offsetY: 0 }, 0.001, 0, 0).scale).toBe(MIN_SCALE)
  })

  it('panViewport_shouldMoveOffset', () => {
    expect(panViewport({ scale: 1, offsetX: 10, offsetY: 20 }, -5, 8)).toEqual({
      scale: 1,
      offsetX: 5,
      offsetY: 28,
    })
  })

  it('wheelZoomFactor_whenScrollUp_shouldZoomIn', () => {
    expect(wheelZoomFactor(-100)).toBeGreaterThan(1)
    expect(wheelZoomFactor(100)).toBeLessThan(1)
    expect(wheelZoomFactor(0)).toBe(1)
  })

  it('viewportTransform_shouldComposeTranslateAndScale', () => {
    expect(viewportTransform({ scale: 2, offsetX: 10, offsetY: 20 })).toBe(
      'translate(10 20) scale(2)',
    )
  })
})
