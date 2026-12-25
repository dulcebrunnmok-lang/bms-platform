import { describe, expect, it } from 'vitest'

import {
  DEFAULT_HEAT_MAX,
  DEFAULT_HEAT_MIN,
  MARKER_SIZE,
  clampMarker,
  collectFloorPlanPointIds,
  emptyFloorPlan,
  heatColor,
  nextPlanId,
  polygonBox,
  polygonCenter,
  readFloorPlan,
  writeFloorPlan,
  type FloorPlanModel,
} from './floorplan'

function model(): FloorPlanModel {
  return {
    ...emptyFloorPlan(),
    width: 1000,
    height: 600,
    imageFileId: '42',
    polygons: [
      {
        id: 'zone-1',
        name: '会议室',
        points: [
          { x: 100, y: 100 },
          { x: 300, y: 100 },
          { x: 300, y: 260 },
          { x: 100, y: 260 },
        ],
        pointId: '11',
        min: 18,
        max: 28,
        spaceId: '9001',
      },
    ],
    markers: [
      {
        id: 'equip-1',
        kind: 'EQUIP',
        x: 200,
        y: 180,
        label: '风机盘管 1',
        equipId: '7001',
        pointId: null,
      },
      {
        id: 'sensor-1',
        kind: 'SENSOR',
        x: 220,
        y: 200,
        label: '房间温度',
        equipId: null,
        pointId: '11',
      },
    ],
  }
}

describe('floor plan model', () => {
  it('writeFloorPlan_thenReadFloorPlan_shouldKeepPolygonsAndMarkers', () => {
    const content = writeFloorPlan(model())
    const restored = readFloorPlan(content as unknown as Record<string, unknown>)
    expect(restored.width).toBe(1000)
    expect(restored.imageFileId).toBe('42')
    expect(restored.polygons).toHaveLength(1)
    expect(restored.polygons[0]?.name).toBe('会议室')
    expect(restored.polygons[0]?.pointId).toBe('11')
    expect(restored.polygons[0]?.spaceId).toBe('9001')
    expect(restored.polygons[0]?.min).toBe(18)
    expect(restored.markers).toHaveLength(2)
    expect(restored.markers[1]?.pointId).toBe('11')
    expect(restored.markers[0]?.equipId).toBe('7001')
  })

  it('readFloorPlan_whenElementIsPlainRect_shouldIgnoreIt', () => {
    const restored = readFloorPlan({
      width: 800,
      height: 600,
      elements: [{ id: 'el-1', type: 'RECT', x: 0, y: 0, width: 10, height: 10 }],
    })
    expect(restored.polygons).toEqual([])
    expect(restored.markers).toEqual([])
  })

  it('polygonBox_shouldReturnBoundingBox', () => {
    expect(
      polygonBox([
        { x: 10, y: 20 },
        { x: 110, y: 20 },
        { x: 60, y: 120 },
      ]),
    ).toEqual({ x: 10, y: 20, width: 100, height: 100 })
  })

  it('polygonCenter_shouldAverageVertices', () => {
    expect(
      polygonCenter([
        { x: 0, y: 0 },
        { x: 100, y: 0 },
        { x: 100, y: 100 },
      ]),
    ).toEqual({ x: 200 / 3, y: 100 / 3 })
  })

  it('heatColor_shouldClampAndMapStops', () => {
    expect(heatColor(18, 18, 28)).toBe('rgb(37, 99, 235)')
    expect(heatColor(28, 18, 28)).toBe('rgb(239, 68, 68)')
    expect(heatColor(10, 18, 28)).toBe('rgb(37, 99, 235)')
    expect(heatColor(40, 18, 28)).toBe('rgb(239, 68, 68)')
  })

  it('heatColor_whenValueOrRangeInvalid_shouldReturnNull', () => {
    expect(heatColor(null, 18, 28)).toBeNull()
    expect(heatColor(20, 30, 20)).toBeNull()
    expect(heatColor(Number.NaN, 18, 28)).toBeNull()
  })

  it('collectFloorPlanPointIds_shouldDeduplicate', () => {
    expect(collectFloorPlanPointIds(model())).toEqual(['11'])
  })

  it('nextPlanId_shouldSkipUsedIds', () => {
    expect(nextPlanId(model(), 'marker')).toBe('marker-1')
  })

  it('clampMarker_shouldKeepMarkerInsideCanvas', () => {
    const current = model()
    expect(clampMarker(current, -20, 1000)).toEqual({ x: 0, y: 600 - MARKER_SIZE })
    expect(clampMarker(current, 500, 300)).toEqual({ x: 500, y: 300 })
  })

  it('emptyFloorPlan_shouldUseDefaultHeatRange', () => {
    const empty = emptyFloorPlan()
    expect(empty.polygons).toEqual([])
    expect(empty.width).toBeGreaterThan(0)
    expect(DEFAULT_HEAT_MIN).toBeLessThan(DEFAULT_HEAT_MAX)
  })
})
