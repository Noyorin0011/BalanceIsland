package com.noyorin.balanceisland.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.providers.ProviderRegistry

@Composable
fun ProviderLogo(provider: Provider, sizeDp: Int) {
    val spec = ProviderRegistry.iconSpec(provider)
    val bgColor = spec.badgeBackgroundArgb
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .then(
                if (bgColor != null) {
                    Modifier
                        .background(Color(bgColor), CircleShape)
                        .padding(3.dp)
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(spec.drawableRes),
            contentDescription = provider.displayName,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit
        )
    }
}
