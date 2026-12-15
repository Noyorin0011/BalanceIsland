package com.noyorin.balanceisland.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun SectionPanel(
    title: String,
    modifier: Modifier = Modifier,
    helpTitle: String? = null,
    helpBody: String? = null,
    tint: Color = Color.Unspecified,
    headerAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    AeroGlassCard(
        modifier = modifier,
        tint = tint,
        provideNestedLayer = true
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!helpBody.isNullOrBlank()) {
                HelpInfoButton(title = helpTitle ?: title, body = helpBody)
            }
            Spacer(Modifier.weight(1f))
            if (headerAction != null) {
                headerAction()
            }
        }
        HorizontalDivider(color = aeroDividerColor())
        content()
    }
}
