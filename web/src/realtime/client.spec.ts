import { afterEach, describe, expect, it, vi } from 'vitest'

import { RealtimeClient, type RealtimeClientOptions } from './client'
import type { RealtimeTransport, RealtimeTransportHandlers } from './stompTransport'
import type { ConnectionState, RealtimeValue } from './types'

class FakeTransport implements RealtimeTransport {
  startCount = 0

  headers: Record<string, string> | null = null

  handlers: RealtimeTransportHandlers | null = null

  readonly sent: { destination: string; payload: unknown }[] = []

  start(headers: Record<string, string>, handlers: RealtimeTransportHandlers): void {
    this.startCount += 1
    this.headers = headers
    this.handlers = handlers
  }

  stop(): void {
    this.handlers = null
  }

  send(destination: string, payload: unknown): void {
    this.sent.push({ destination, payload })
  }

  connect(): void {
    this.handlers?.onConnect()
  }

  close(): void {
    this.handlers?.onClose()
  }

  push(body: string): void {
    this.handlers?.onMessage(body)
  }
}

interface Harness {
  client: RealtimeClient
  transport: FakeTransport
  states: ConnectionState[]
  values: RealtimeValue[]
  acks: unknown[]
  commands: unknown[]
  alarms: unknown[]
}

function createHarness(overrides: Partial<RealtimeClientOptions> = {}): Harness {
  const transport = new FakeTransport()
  const states: ConnectionState[] = []
  const values: RealtimeValue[] = []
  const acks: unknown[] = []
  const commands: unknown[] = []
  const alarms: unknown[] = []
  const client = new RealtimeClient({
    transport,
    getAccessToken: () => 'token-1',
    getProjectId: () => '9',
    onValues: (items) => values.push(...items),
    onAck: (ack) => acks.push(ack),
    onCommand: (message) => commands.push(message),
    onAlarm: (message) => alarms.push(message),
    onStateChange: (state) => states.push(state),
    random: () => 0,
    ...overrides,
  })
  return { client, transport, states, values, acks, commands, alarms }
}

afterEach(() => {
  vi.useRealTimers()
})

describe('RealtimeClient', () => {
  it('connect_whenTokenAndProjectPresent_shouldStartTransportWithHeaders', () => {
    const { client, transport } = createHarness()

    client.connect()

    expect(transport.startCount).toBe(1)
    expect(transport.headers).toEqual({
      Authorization: 'Bearer token-1',
      'X-Project-Id': '9',
    })
  })

  it('connect_whenMissingProject_shouldNotStartTransport', () => {
    const { client, transport, states } = createHarness({ getProjectId: () => null })

    client.connect()

    expect(transport.startCount).toBe(0)
    expect(states).toEqual(['disconnected'])
  })

  it('subscribe_whenConnected_shouldPublishViewAndPoints', () => {
    const { client, transport } = createHarness()

    client.connect()
    transport.connect()
    client.subscribe('view-1', ['100', '101'])

    expect(transport.sent).toEqual([
      {
        destination: '/app/rt.subscribe',
        payload: { viewId: 'view-1', pointIds: ['100', '101'] },
      },
    ])
  })

  it('subscribe_whenBeforeConnect_shouldSendAllViewsAfterConnect', () => {
    const { client, transport } = createHarness()

    client.subscribe('view-1', ['100'])
    client.connect()
    transport.connect()

    expect(transport.sent).toHaveLength(1)
    expect(transport.sent[0].payload).toEqual({ viewId: 'view-1', pointIds: ['100'] })
  })

  it('unsubscribe_whenConnected_shouldPublishUnsubscribe', () => {
    const { client, transport } = createHarness()

    client.connect()
    transport.connect()
    client.subscribe('view-1', ['100'])
    client.unsubscribe('view-1')

    expect(transport.sent.at(-1)).toEqual({
      destination: '/app/rt.unsubscribe',
      payload: { viewId: 'view-1' },
    })
  })

  it('message_whenPush_shouldParseRealtimeValues', () => {
    const { client, transport, values } = createHarness()

    client.connect()
    transport.connect()
    transport.push(
      JSON.stringify({ t: 'rt', viewId: 'view-1', items: [['100', 1735689600000, 23.6, 0]] }),
    )

    expect(values).toEqual([{ pointId: '100', ts: 1735689600000, value: 23.6, quality: 0 }])
  })

  it('message_whenAck_shouldReportIgnoredPoints', () => {
    const { client, transport, acks } = createHarness()

    client.connect()
    transport.connect()
    transport.push(
      JSON.stringify({
        t: 'rt.ack',
        viewId: 'view-1',
        accepted: 1,
        ignored: ['999'],
        reason: null,
      }),
    )

    expect(acks).toEqual([
      { t: 'rt.ack', viewId: 'view-1', accepted: 1, ignored: ['999'], reason: null },
    ])
  })

  it('message_whenCommandStatus_shouldNotifyOnCommand', () => {
    const { client, transport, commands } = createHarness()

    client.connect()
    transport.connect()
    transport.push(
      JSON.stringify({
        t: 'cmd.status',
        command: { id: '1001', pointId: '100', status: 'TIMEOUT', targetValue: 22.5 },
      }),
    )

    expect(commands).toEqual([
      {
        t: 'cmd.status',
        command: {
          id: '1001',
          pointId: '100',
          status: 'TIMEOUT',
          targetValue: 22.5,
          equipId: undefined,
          source: undefined,
          requestedBy: undefined,
          rejectReason: null,
          sentAt: undefined,
          ackedAt: undefined,
          readbackValue: null,
          expireAt: undefined,
        },
      },
    ])
  })

  it('message_whenAlarmPush_shouldNotifyOnAlarm', () => {
    const { client, transport, alarms } = createHarness()

    client.connect()
    transport.connect()
    transport.push(
      JSON.stringify({
        t: 'alarm',
        event: {
          id: '3001',
          projectId: '9',
          ruleId: '1',
          pointId: '100',
          level: 2,
          status: 'ACTIVE_UNACK',
          triggerValue: 31,
          triggeredAt: '2026-12-24T12:00:00Z',
        },
      }),
    )

    expect(alarms).toHaveLength(1)
    expect(alarms[0]).toMatchObject({
      t: 'alarm',
      event: { id: '3001', pointId: '100', level: 2, status: 'ACTIVE_UNACK' },
    })
  })

  it('close_whenConnected_shouldReconnectWithBackoffAndResubscribe', () => {
    vi.useFakeTimers()
    const { client, transport, states } = createHarness()

    client.connect()
    transport.connect()
    client.subscribe('view-1', ['100'])
    transport.close()

    expect(states).toEqual(['connecting', 'connected', 'disconnected'])
    expect(transport.startCount).toBe(1)

    vi.advanceTimersByTime(800)

    expect(transport.startCount).toBe(2)
    transport.connect()

    expect(transport.sent.at(-1)).toEqual({
      destination: '/app/rt.subscribe',
      payload: { viewId: 'view-1', pointIds: ['100'] },
    })
  })

  it('disconnect_whenReconnectPending_shouldCancelTimerAndClearViews', () => {
    vi.useFakeTimers()
    const { client, transport } = createHarness()

    client.connect()
    transport.connect()
    client.subscribe('view-1', ['100'])
    transport.close()
    client.disconnect()

    vi.advanceTimersByTime(60_000)

    expect(transport.startCount).toBe(1)
    expect(client.getState()).toBe('idle')
  })
})
