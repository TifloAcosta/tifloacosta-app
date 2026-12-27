package com.tifloacosta.nativeprototype

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** One topic at a time; a single Back action always returns to its parent. */
@Composable
internal fun NativeUsageGuideScreen(onBack: () -> Unit) {
    val uiLanguage = LocalNativeUiLanguage.current
    var selected by rememberSaveable { mutableStateOf("") }
    val rootScroll = rememberScrollState()
    val detailScroll = rememberScrollState()
    fun goBack() {
        if (selected.isNotEmpty()) selected = "" else onBack()
    }
    BackHandler { goBack() }
    LaunchedEffect(selected) {
        if (selected.isNotEmpty()) detailScroll.scrollTo(0)
    }
    Column(
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TextButton(onClick = ::goBack) { Text(NativeUiText.get(uiLanguage, "back")) }
        Text(
            if (selected.isEmpty()) NativeUsageGuideStrings.get(uiLanguage, "guide")
            else NativeUsageGuideStrings.title(uiLanguage, selected),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() }
        )
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth()
                .verticalScroll(if (selected.isEmpty()) rootScroll else detailScroll),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (selected.isNotEmpty()) {
                NativeUsageGuideStrings.paragraphs(uiLanguage, selected).forEach { paragraph ->
                    Text(paragraph, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                }
            } else {
                val topics = NativeUsageGuideStrings.topics()
                Surface(color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column {
                        topics.forEachIndexed { index, topic ->
                            if (index > 0) NativeHomeMenuDivider()
                            NativeHomeDestinationRow(NativeUsageGuideStrings.title(uiLanguage, topic)) {
                                selected = topic
                            }
                        }
                    }
                }
            }
        }
    }
}
