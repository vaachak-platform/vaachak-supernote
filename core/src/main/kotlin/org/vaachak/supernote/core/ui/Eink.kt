package org.vaachak.supernote.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Building blocks for e-ink screens: black on white, 2 dp outlines, no shadows, no ripples that
 * linger, and touch targets of at least 48 dp. Shared by every Vaachak Supernote app.
 */
object Eink {
    val Border = 2.dp
    val Radius = 12.dp
    val Target = 52.dp
    val Shape = RoundedCornerShape(Radius)
}

/** Pill-shaped choice; the selected one is solid black. */
@Composable
fun EinkChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(percent = 50),
        color = if (selected) Color.Black else Color.White,
        contentColor = if (selected) Color.White else Color.Black,
        border = BorderStroke(1.5.dp, Color.Black),
        modifier = modifier.heightIn(min = 44.dp).semantics { this.selected = selected }
    ) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Square outlined button holding one icon. */
@Composable
fun EinkIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    outlined: Boolean = true,
    enabled: Boolean = true
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = Eink.Shape,
        color = Color.White,
        contentColor = Color.Black,
        border = if (outlined) BorderStroke(Eink.Border, Color.Black) else null,
        modifier = modifier.size(Eink.Target).semantics { contentDescription = description }
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null) }
    }
}

/** Solid black call to action. */
@Composable
fun EinkPrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = Color.Black,
        contentColor = Color.White,
        modifier = modifier.heightIn(min = Eink.Target)
    ) {
        Row(
            Modifier.padding(PaddingValues(horizontal = 24.dp, vertical = 14.dp)),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) Icon(icon, contentDescription = null)
            Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Outlined secondary action. */
@Composable
fun EinkOutlinedButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        shape = Eink.Shape,
        color = Color.White,
        contentColor = Color.Black,
        border = BorderStroke(Eink.Border, Color.Black),
        modifier = modifier.heightIn(min = 44.dp)
    ) {
        Box(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Icon over a short label, for toolbars at the bottom of readers. */
@Composable
fun EinkToolbarButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null
) {
    Surface(
        onClick = onClick,
        color = Color.White,
        contentColor = Color.Black,
        modifier = modifier.heightIn(min = 60.dp).semantics { role = Role.Button }
    ) {
        androidx.compose.foundation.layout.Column(
            Modifier.padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(icon, contentDescription = null)
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            if (detail != null) Text(detail, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** Thin outlined progress bar; [fraction] is clamped to 0..1. */
@Composable
fun EinkProgress(fraction: Float, modifier: Modifier = Modifier, height: Dp = 6.dp) {
    Box(
        modifier.fillMaxWidth().height(height)
            .border(1.5.dp, Color.Black, RoundedCornerShape(4.dp))
    ) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(Color.Black))
    }
}

/** Small upper-case heading above a group of rows. */
@Composable
fun EinkSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold
    )
}

/** Outlined, rounded container for a group of rows. */
@Composable
fun EinkCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        contentColor = Color.Black,
        border = BorderStroke(Eink.Border, Color.Black),
        modifier = modifier,
        content = content
    )
}
