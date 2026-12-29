package com.tifloacosta.nativeprototype

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** One clickable, labeled navigation row; the stripe and chevron are decorative. */
@Composable
internal fun NativeHomeDestinationRow(label: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(4.dp).height(28.dp).background(nativeBrandDecoration, RoundedCornerShape(2.dp)))
        Text(label, modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge, color = colors.onSurface)
        Canvas(Modifier.size(12.dp)) {
            val x = size.width * 0.3f
            val right = size.width * 0.7f
            val stroke = 2.dp.toPx()
            drawLine(colors.onSurfaceVariant, Offset(x, size.height * 0.2f),
                Offset(right, size.height * 0.5f), strokeWidth = stroke)
            drawLine(colors.onSurfaceVariant, Offset(right, size.height * 0.5f),
                Offset(x, size.height * 0.8f), strokeWidth = stroke)
        }
    }
}

@Composable
internal fun NativeHomeMenuDivider() {
    HorizontalDivider(modifier = Modifier.padding(start = 32.dp),
        color = MaterialTheme.colorScheme.outlineVariant)
}
