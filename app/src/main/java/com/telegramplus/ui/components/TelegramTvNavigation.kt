package com.telegramplus.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telegramplus.ui.theme.DisplayFontFamily
import com.telegramplus.ui.theme.TvBrandBlue
import kotlinx.coroutines.delay

enum class TelegramTvTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    HOME("home", "Ana Sayfa", Icons.Rounded.Home, Icons.Outlined.Home, "nav_home"),
    MOVIES("movies", "Filmler", Icons.Rounded.Movie, Icons.Outlined.Movie, "nav_movies"),
    COURSES("courses", "Kurslar", Icons.Rounded.School, Icons.Outlined.School, "nav_courses"),
    SETTINGS("settings", "Ayarlar", Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings")
}

@Composable
fun TelegramTvLogo(
    fontSize: TextUnit = 20.sp,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val clickableMod = if (onClick != null) {
        modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .testTag("telegram_tv_logo_button")
    } else {
        modifier
    }

    Row(
        modifier = clickableMod,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "Telegram",
            color = TvBrandBlue,
            fontFamily = DisplayFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = fontSize,
            letterSpacing = (-0.4).sp
        )
        Surface(
            color = Color.White,
            shape = RoundedCornerShape(6.dp),
            shadowElevation = 1.dp
        ) {
            Text(
                text = "TV",
                color = Color.Black,
                fontFamily = DisplayFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = (fontSize.value * 0.65f).sp,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

/**
 * Sequential Telegram [TV] entrance animation matching Screen_Recording_20261128_233109_Google.mp4:
 * blue "Telegram" appears first, followed smoothly by the white "TV" rounded pill fading in.
 */
@Composable
fun AnimatedTelegramTvBadge(
    key: Any? = Unit,
    fontSize: TextUnit = 20.sp,
    sequentialDelayMs: Long = 260L,
    modifier: Modifier = Modifier
) {
    var telegramShown by remember(key) { mutableStateOf(false) }
    var tvPillShown by remember(key) { mutableStateOf(false) }

    LaunchedEffect(key) {
        telegramShown = false
        tvPillShown = false
        delay(50L)
        telegramShown = true
        delay(sequentialDelayMs)
        tvPillShown = true
    }

    val telegramAlpha by animateFloatAsState(
        targetValue = if (telegramShown) 1f else 0f,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "tg_text_alpha"
    )
    val tvAlpha by animateFloatAsState(
        targetValue = if (tvPillShown) 1f else 0f,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "tv_pill_alpha"
    )
    val tvScale by animateFloatAsState(
        targetValue = if (tvPillShown) 1f else 0.88f,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "tv_pill_scale"
    )

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "Telegram",
            color = TvBrandBlue,
            fontFamily = DisplayFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = fontSize,
            letterSpacing = (-0.4).sp,
            modifier = Modifier.graphicsLayer { alpha = telegramAlpha }
        )
        Surface(
            color = Color.White,
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier.graphicsLayer {
                alpha = tvAlpha
                scaleX = tvScale
                scaleY = tvScale
            }
        ) {
            Text(
                text = "TV",
                color = Color.Black,
                fontFamily = DisplayFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = (fontSize.value * 0.65f).sp,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
fun MiniTelegramTvBadge(
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = "Telegram",
            color = TvBrandBlue,
            fontFamily = DisplayFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            letterSpacing = (-0.2).sp
        )
        Surface(
            color = Color.White,
            shape = RoundedCornerShape(4.dp)
        ) {
            Text(
                text = "TV",
                color = Color.Black,
                fontFamily = DisplayFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 8.5.sp,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }
    }
}

@Composable
fun TelegramTvBottomNav(
    selectedTab: TelegramTvTab,
    onSelectTab: (TelegramTvTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = scheme.surfaceContainer,
            shape = RoundedCornerShape(36.dp),
            border = BorderStroke(1.dp, scheme.outline),
            shadowElevation = 12.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TelegramTvTab.entries.forEach { tab ->
                    val isSelected = tab == selectedTab
                    val tint = if (isSelected) scheme.onSurface else scheme.onSurfaceVariant
                    val interactionSource = remember { MutableInteractionSource() }
                    Surface(
                        color = if (isSelected) scheme.surfaceContainerHighest else Color.Transparent,
                        shape = RoundedCornerShape(28.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .clickable(
                                interactionSource = interactionSource,
                                indication = ripple(bounded = true, color = scheme.onSurface),
                                role = Role.Tab,
                                onClick = { onSelectTab(tab) }
                            )
                            .testTag(tab.testTag)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        ) {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label,
                                tint = tint,
                                modifier = Modifier.size(21.dp)
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = tab.label,
                                color = tint,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = MaterialTheme.typography.labelMedium.fontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TelegramTvNavRail(
    selectedTab: TelegramTvTab,
    onSelectTab: (TelegramTvTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    NavigationRail(
        containerColor = scheme.surfaceContainer,
        contentColor = scheme.onSurface,
        modifier = modifier
    ) {
        Spacer(Modifier.height(16.dp))
        TelegramTvTab.entries.forEach { tab ->
            val isSelected = tab == selectedTab
            NavigationRailItem(
                selected = isSelected,
                onClick = { onSelectTab(tab) },
                icon = {
                    Icon(
                        imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = tab.label
                    )
                },
                label = {
                    Text(
                        text = tab.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .testTag(tab.testTag)
            )
        }
    }
}
