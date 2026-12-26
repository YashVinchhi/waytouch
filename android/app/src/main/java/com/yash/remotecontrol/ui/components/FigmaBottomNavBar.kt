package com.yash.remotecontrol.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yash.remotecontrol.ui.NavTab
import com.yash.remotecontrol.ui.theme.FigmaBlue
import com.yash.remotecontrol.ui.theme.FigmaCoral
import com.yash.remotecontrol.ui.theme.FigmaGreen
import com.yash.remotecontrol.ui.theme.FigmaPurple
import com.yash.remotecontrol.ui.theme.FigmaYellow
import com.yash.remotecontrol.ui.theme.LocalWayTouchColors

private data class NavSpec(
    val tab: NavTab,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val accent: Color,
    val contentColor: Color
)

private val NAV_SPECS = listOf(
    NavSpec(NavTab.TRACKPAD, Icons.Rounded.TouchApp, Icons.Outlined.TouchApp, FigmaBlue, Color.White),
    NavSpec(NavTab.APPS, Icons.Rounded.Apps, Icons.Outlined.Apps, FigmaCoral, Color.White),
    NavSpec(NavTab.SERVICES, Icons.Rounded.Dns, Icons.Outlined.Dns, FigmaGreen, Color.Black),
    NavSpec(NavTab.KEYBOARD, Icons.Rounded.Keyboard, Icons.Outlined.Keyboard, FigmaPurple, Color.White),
    NavSpec(NavTab.MONITOR, Icons.Rounded.Speed, Icons.Outlined.Speed, FigmaYellow, Color.Black)
)

@Composable
fun FigmaBottomNavBar(
    selectedTab: NavTab,
    onSelectTab: (NavTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalWayTouchColors.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = colors.surface,
        border = BorderStroke(1.5.dp, colors.border),
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NAV_SPECS.forEach { spec ->
                val isSelected = spec.tab == selectedTab
                val pillColor by animateColorAsState(
                    targetValue = if (isSelected) spec.accent else Color.Transparent,
                    label = "navPillColor"
                )
                val fgColor by animateColorAsState(
                    targetValue = if (isSelected) spec.contentColor else colors.inkSecondary,
                    label = "navFgColor"
                )
                val scale by animateFloatAsState(
                    targetValue = if (isSelected) 1.0f else 0.96f,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "navScale"
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .clip(RoundedCornerShape(18.dp))
                        .background(pillColor)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectTab(spec.tab) }
                        )
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (isSelected) spec.selectedIcon else spec.unselectedIcon,
                        contentDescription = spec.tab.label,
                        tint = fgColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = spec.tab.label,
                        color = fgColor,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
