package com.avatarping.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avatarping.ui.theme.AvatarPingColors
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(
    @DrawableRes logoResId: Int,
    onFinished: () -> Unit
) {
    LaunchedEffect(Unit) {
        delay(900L)
        onFinished()
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        AvatarPingColors.DeepNavy,
                        Color(red = 11f / 255f, green = 19f / 255f, blue = 40f / 255f),
                        AvatarPingColors.DeepNavy
                    )
                )
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = logoResId),
            contentDescription = "AvatarPing Logo",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(164.dp)
                .clip(CircleShape)
        )
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = "AvatarPing",
            style = MaterialTheme.typography.headlineLarge.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                color = AvatarPingColors.TextPrimary
            )
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Fast. Secure. Connected.",
            style = MaterialTheme.typography.bodyMedium.copy(color = AvatarPingColors.TextSecondary)
        )
    }
}

private typealias Color = androidx.compose.ui.graphics.Color
