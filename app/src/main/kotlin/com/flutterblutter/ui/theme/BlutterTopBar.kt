package com.flutterblutter.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Shared top app bar used across secondary screens. Renders the screen title
 * with a consistent style and an optional back arrow wired to [onBack].
 *
 * Uses a surface-colored (transparent) bar so it blends with the screen body
 * under both light/dark and Material You dynamic themes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlutterTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    TopAppBar(
        title = { Text(title) },
        modifier = modifier,
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            titleContentColor = androidx.compose.material3.MaterialTheme.colorScheme.onBackground,
        ),
    )
}
