package dev.veil.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Text
import dev.veil.launcher.LauncherState
import kotlinx.coroutines.delay

@Composable
internal fun HomeSearch(state: LauncherState, onDismiss: () -> Unit) {
    val input = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var query by remember { mutableStateOf("") }
    val term = remember(query) { keyOf(query) }
    val titles = remember(term, state.items) {
        if (term.isEmpty()) emptyList() else state.items.filter {
            it.category != "Canal" && keyOf(it.title).contains(term)
        }
    }
    val apps = remember(term, state.apps) {
        if (term.isEmpty()) emptyList() else state.apps.filter { keyOf(it.label).contains(term) }
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(510.dp).clip(RoundedCornerShape(22.dp)).background(Veil.Sheet).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Buscar no Veil", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            BasicTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                textStyle = TextStyle(color = Veil.Text, fontSize = 16.sp),
                cursorBrush = SolidColor(Veil.Accent),
                modifier = Modifier.fillMaxWidth().focusRequester(input)
                    .clip(RoundedCornerShape(12.dp)).background(Veil.GlassStrong).padding(12.dp),
                decorationBox = { field ->
                    if (query.isEmpty()) Text("Nome de um app, filme ou série", color = Veil.Text.copy(alpha = 0.6f))
                    field()
                },
            )
            if (term.isNotEmpty() && titles.isEmpty() && apps.isEmpty()) {
                Text("Nenhum resultado no seu histórico e nos seus apps.", fontSize = 12.sp)
            }
            LazyColumn(Modifier.heightIn(max = 216.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(titles, key = { it.key }) { item ->
                    Pill(onClick = { onDismiss(); state.open(item) }, modifier = Modifier.fillMaxWidth()) {
                        Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                items(apps, key = { "app:" + it.pkg }) { app ->
                    AppPill(app, onClick = { onDismiss(); state.launch(app) }, onLongClick = null)
                }
            }
        }
    }
    LaunchedEffect(input) {
        delay(90)
        input.requestFocus()
        keyboard?.show()
    }
}
