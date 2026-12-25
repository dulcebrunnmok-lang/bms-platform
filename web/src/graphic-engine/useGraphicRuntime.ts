import { computed, ref, shallowRef } from 'vue'

import { graphicApi, type GraphicRuntime } from '@/api/graphics'
import { ApiError } from '@/api/http'
import { useRealtimeStore } from '@/stores/realtime'

import { bindElements, collectPointIds, normalizeContent } from './resolve'
import { mergeSymbols } from './builtinSymbols'
import { elementStates } from './state'
import { prepareSymbols, type PreparedSymbol } from './symbols'

/**
 * 画面运行态：加载已发布内容、按视图订阅实时值并计算图元状态。
 *
 * <p>实时值统一通过 realtime store 获取（dev-conventions 5），订阅视图 ID 为
 * {@code graphic-{id}}；断线时 store 保留旧值，展示层用 isCommunicationLost 置灰。
 */
export function useGraphicRuntime() {
  const realtime = useRealtimeStore()

  const runtime = shallowRef<GraphicRuntime | null>(null)

  const symbols = ref<Record<string, PreparedSymbol>>({})

  const loading = ref(false)

  const errorMessage = ref<string | null>(null)

  let viewId: string | null = null

  let symbolsLoaded = false

  const content = computed(() =>
    runtime.value == null ? null : normalizeContent(runtime.value.content),
  )

  const bound = computed(() =>
    content.value == null ? [] : bindElements(content.value, runtime.value?.bindings),
  )

  const states = computed(() =>
    elementStates(bound.value, realtime.values, realtime.isCommunicationLost),
  )

  const pointCount = computed(() => collectPointIds(bound.value).length)

  const publishedVersion = computed(() => runtime.value?.publishedVersion ?? 0)

  async function load(graphicId: string, equipId?: string | null): Promise<void> {
    loading.value = true
    errorMessage.value = null
    unsubscribe()
    runtime.value = null
    try {
      const loaded = await graphicApi.runtime(graphicId, equipId ?? undefined)
      runtime.value = loaded
      subscribe(graphicId)
    } catch (error) {
      errorMessage.value =
        error instanceof ApiError ? error.message : '加载画面失败，请稍后重试'
    } finally {
      loading.value = false
    }
    void ensureSymbols()
  }

  /** 图元库加载失败不影响画面渲染：SYMBOL 图元退化为占位框。 */
  async function ensureSymbols(): Promise<void> {
    if (symbolsLoaded) {
      return
    }
    try {
      symbols.value = prepareSymbols(mergeSymbols(await graphicApi.symbols()))
      symbolsLoaded = true
    } catch {
      symbols.value = prepareSymbols(mergeSymbols([]))
    }
  }

  /** 画面内容变化（重新发布、切换设备）后按新的点位集合重新订阅。 */
  function subscribe(graphicId: string): void {
    const pointIds = collectPointIds(bound.value)
    viewId = `graphic-${graphicId}`
    if (pointIds.length > 0) {
      realtime.subscribeView(viewId, pointIds)
    }
  }

  function unsubscribe(): void {
    if (viewId != null) {
      realtime.unsubscribeView(viewId)
      viewId = null
    }
  }

  function clear(): void {
    unsubscribe()
    runtime.value = null
    errorMessage.value = null
  }

  return {
    runtime,
    content,
    bound,
    states,
    symbols,
    loading,
    errorMessage,
    pointCount,
    publishedVersion,
    load,
    clear,
  }
}
