package com.yash.remotecontrol.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yash.remotecontrol.domain.model.RemoteApp
import com.yash.remotecontrol.ui.theme.FigmaBlue
import com.yash.remotecontrol.ui.theme.FigmaCoral
import com.yash.remotecontrol.ui.theme.FigmaGreen
import com.yash.remotecontrol.ui.theme.FigmaPurple
import com.yash.remotecontrol.ui.theme.FigmaYellow
import com.yash.remotecontrol.ui.theme.LocalWayTouchColors

private val APP_PALETTE = listOf(FigmaCoral, FigmaBlue, FigmaPurple, FigmaGreen, FigmaYellow)

@Composable
fun AppsScreen(
    apps: List<RemoteApp>,
    appIcons: Map<String, Bitmap>,
    isLoading: Boolean,
    errorMessage: String?,
    onLaunchApp: (RemoteApp) -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalWayTouchColors.current
    var searchQuery by remember { mutableStateOf("") }
    val filtered = remember(apps, searchQuery) {
        if (searchQuery.isBlank()) apps
        else apps.filter { it.name.contains(searchQuery.trim(), ignoreCase = true) }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Search + Refresh Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                singleLine = true,
                placeholder = { Text("Search PC apps...", fontSize = 14.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = FigmaCoral,
                shadowElevation = 2.dp
            ) {
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh apps",
                        tint = Color.White
                    )
                }
            }
        }

        when {
            isLoading && apps.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = FigmaCoral)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Loading PC apps...", color = colors.inkSecondary)
                    }
                }
            }

            errorMessage != null && apps.isEmpty() -> {
                EmptyErrorCard(
                    message = errorMessage,
                    accent = FigmaCoral,
                    onRetry = onRefresh,
                    onOpenSettings = onOpenSettings
                )
            }

            filtered.isEmpty() -> {
                EmptyErrorCard(
                    message = if (apps.isEmpty()) "No apps configured on PC." else "No apps match \"$searchQuery\".",
                    accent = FigmaCoral,
                    onRetry = onRefresh,
                    onOpenSettings = onOpenSettings
                )
            }

            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(
                        items = filtered,
                        key = { _, item -> "${item.name}:${item.cmd}" },
                        contentType = { _, _ -> "app_card" }
                    ) { index, app ->
                        val accent = APP_PALETTE[index % APP_PALETTE.size]
                        val bmp = appIcons[app.iconName]
                        AppGridCard(
                            app = app,
                            iconBitmap = bmp,
                            accent = accent,
                            onClick = { onLaunchApp(app) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppGridCard(
    app: RemoteApp,
    iconBitmap: Bitmap?,
    accent: Color,
    onClick: () -> Unit
) {
    val colors = LocalWayTouchColors.current

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        border = BorderStroke(1.5.dp, colors.border),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap.asImageBitmap(),
                        contentDescription = app.name,
                        modifier = Modifier.size(34.dp)
                    )
                } else {
                    Text(
                        text = app.name.take(1).uppercase(),
                        color = accent,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 22.sp
                    )
                }
            }

            Text(
                text = app.name,
                color = colors.ink,
                style = MaterialTheme.typography.titleMedium,
                fontSize = 14.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun EmptyErrorCard(
    message: String,
    accent: Color,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val colors = LocalWayTouchColors.current
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.surface,
            border = BorderStroke(1.5.dp, colors.border),
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = message,
                    color = colors.inkSecondary,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onRetry,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onOpenSettings,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Host IP", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
