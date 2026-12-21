package com.sonorama.app.ui.components

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex

/**
 * 长按拖动重排的共享状态。
 *
 * Compose 自带的 LazyColumn 没有拖动排序，这里用最朴素的实现：
 * 长按某一行 → 这一行跟着手指走（graphicsLayer 平移），
 * 中心越过邻居时立刻调用 onMove 交换数据，列表是真的重排。
 */
class DragReorderState {
    var draggingIndex by mutableStateOf(-1)
    var offset by mutableStateOf(0f)

    /** 最近一次拖动结束的时间，用来吞掉松手后误触的那一下点击。 */
    var lastDragEndAt: Long = 0L

    val isDragging: Boolean get() = draggingIndex >= 0

    /** 刚拖完 350ms 内的点击当误触处理：拖完不该顺带把这一行点开/播放。 */
    fun shouldIgnoreClick(): Boolean =
        android.os.SystemClock.uptimeMillis() - lastDragEndAt < 350L
}

@Composable
fun rememberDragReorderState(): DragReorderState = remember { DragReorderState() }

/**
 * 给 LazyColumn 里的一行挂长按拖动。
 *
 * @param key 这一行的稳定 key（重排时不能变，否则手势会被打断）
 * @param index 当前在数据里的下标
 * @param state 拖动状态
 * @param listState 所在列表的 state，用来判断手指落在哪一行
 * @param indexOffset 列表开头插了几个非数据项（比如「新建」按钮），数据下标 = listIndex - offset
 * @param onMove 把 from 挪到 to，由数据层实现
 */
@Composable
fun Modifier.dragToReorder(
    key: Any,
    index: Int,
    state: DragReorderState,
    listState: LazyListState,
    indexOffset: Int = 0,
    onMove: (from: Int, to: Int) -> Unit
): Modifier {
    // 重排后 index 会变，但手势不能重启，所以用 ref 读最新值
    val indexRef = remember { mutableStateOf(index) }
    indexRef.value = index
    val haptics = LocalHapticFeedback.current
    val floating = state.draggingIndex == index

    return this
        .zIndex(if (floating) 1f else 0f)
        .graphicsLayer { translationY = if (floating) state.offset else 0f }
        .pointerInput(key) {
            detectDragGesturesAfterLongPress(
                onDragStart = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    state.draggingIndex = indexRef.value
                    state.offset = 0f
                },
                onDragEnd = {
                    state.lastDragEndAt = android.os.SystemClock.uptimeMillis()
                    state.draggingIndex = -1
                    state.offset = 0f
                },
                onDragCancel = {
                    state.lastDragEndAt = android.os.SystemClock.uptimeMillis()
                    state.draggingIndex = -1
                    state.offset = 0f
                },
                onDrag = onDrag@ { change, amount ->
                    change.consume()
                    state.offset += amount.y
                    val from = state.draggingIndex
                    val visible = listState.layoutInfo.visibleItemsInfo
                    val cur = visible.firstOrNull { it.index - indexOffset == from } ?: return@onDrag
                    // 拖动后这一行在屏幕上的中心点
                    val center = cur.offset + cur.size / 2f + state.offset
                    val target = visible.firstOrNull {
                        val dataIndex = it.index - indexOffset
                        dataIndex >= 0 && dataIndex != from &&
                            center >= it.offset && center <= it.offset + it.size
                    } ?: return@onDrag
                    onMove(from, target.index - indexOffset)
                    // 交换后把视觉位置补回来，避免闪一下
                    state.draggingIndex = target.index - indexOffset
                    state.offset += cur.offset - target.offset
                }
            )
        }
}
