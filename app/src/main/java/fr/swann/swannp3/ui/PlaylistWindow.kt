@file:OptIn(ExperimentalFoundationApi::class)

package fr.swann.swannp3.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.swann.swannp3.data.formatTime

@Composable
fun PlaylistWindow(
    hub: PlayerHub,
    selection: Set<Int>,
    onSelectionChange: (Set<Int>) -> Unit,
    onAdd: () -> Unit,
    onRemove: () -> Unit,
    onSelect: () -> Unit,
    onSort: () -> Unit,
    onList: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val items by hub.items.collectAsState()
    val current by hub.currentIndex.collectAsState()
    val state = rememberLazyListState()

    LaunchedEffect(current) {
        if (current < 0) return@LaunchedEffect
        val visible = state.layoutInfo.visibleItemsInfo
        val inView = visible.any { it.index == current } &&
            visible.firstOrNull()?.index != current && visible.lastOrNull()?.index != current
        if (!inView) state.animateScrollToItem((current - 3).coerceAtLeast(0))
    }

    RetroWindow("ÉDITEUR DE PLAYLIST", modifier) {
        Box(Modifier.weight(1f).fillMaxWidth().lcd().padding(2.dp)) {
            if (items.isEmpty()) {
                RetroText(
                    "Playlist vide.\nAppuie sur + AJOUT\npour charger ta musique.",
                    Modifier.align(Alignment.Center),
                    color = RC.LcdDim, size = 12.sp, maxLines = 3,
                )
            }
            LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
                itemsIndexed(items, key = { i, _ -> i }) { i, t ->
                    val selected = i in selection
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(if (selected) RC.PlSel else Color.Transparent)
                            .combinedClickable(
                                onClick = {
                                    if (selection.isNotEmpty()) {
                                        onSelectionChange(if (selected) selection - i else selection + i)
                                    } else {
                                        hub.playAt(i)
                                    }
                                },
                                onLongClick = { onSelectionChange(if (selected) selection - i else selection + i) },
                            )
                            .padding(horizontal = 4.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val color = if (i == current) RC.PlCur else RC.LcdText
                        RetroText("${i + 1}. ${t.displayName}", Modifier.weight(1f), color = color, size = 12.sp)
                        Spacer(Modifier.width(6.dp))
                        RetroText(formatTime(t.durationMs), color = color, size = 12.sp)
                    }
                }
            }
        }
        Spacer(Modifier.padding(top = 4.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton("+ AJOUT", onAdd)
            Spacer(Modifier.width(3.dp))
            TextButton("- SUPPR", onRemove)
            Spacer(Modifier.width(3.dp))
            TextButton("SÉL", onSelect)
            Spacer(Modifier.width(3.dp))
            TextButton("TRI", onSort)
            Spacer(Modifier.width(3.dp))
            TextButton("LISTE", onList)
            Spacer(Modifier.weight(1f))
            val total = items.sumOf { it.durationMs }
            val label = if (selection.isNotEmpty()) "${selection.size} sél." else "${items.size} / ${formatTime(total)}"
            InfoBox(label)
        }
    }
}
