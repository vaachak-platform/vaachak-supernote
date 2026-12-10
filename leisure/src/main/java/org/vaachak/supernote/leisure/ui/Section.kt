package org.vaachak.supernote.leisure.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.ui.graphics.vector.ImageVector

/** Top-level places in the app. [available] is false for sections planned for a later version. */
enum class Section(val label: String, val icon: ImageVector, val available: Boolean = true) {
    HOME("Home", Icons.Outlined.Home),
    BOOKS("Books", Icons.AutoMirrored.Outlined.MenuBook),
    COMICS("Comics", Icons.Outlined.AutoStories),
    CATALOG("Catalog", Icons.Outlined.Public, available = false),
    SYNC("Sync", Icons.Outlined.Sync, available = false),
    SETTINGS("Settings", Icons.Outlined.Settings)
}
