package org.vaachak.supernote.leisure.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Left navigation rail; settings sit at the bottom, apart from the reading sections. */
@Composable
fun AppRail(selected: Section, onSelect: (Section) -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Row(modifier.fillMaxHeight()) {
        Column(
            Modifier.width(92.dp).fillMaxHeight().padding(horizontal = 8.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                "V", Modifier.fillMaxWidth().padding(bottom = 10.dp),
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Section.entries.filter { it != Section.SETTINGS }.forEach { RailItem(it, it == selected, onSelect) }
            Spacer(Modifier.weight(1f))
            RailItem(Section.SETTINGS, selected == Section.SETTINGS, onSelect)
        }
        VerticalDivider(thickness = 2.dp, color = Color.Black)
    }
}

@Composable
private fun RailItem(section: Section, isSelected: Boolean, onSelect: (Section) -> Unit) {
    Surface(
        onClick = { onSelect(section) },
        enabled = section.available,
        shape = RoundedCornerShape(10.dp),
        color = if (isSelected) Color.Black else Color.White,
        contentColor = if (isSelected) Color.White else Color.Black,
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).testTag("rail:${section.name}").semantics { selected = isSelected }
    ) {
        Column(
            Modifier.padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(section.icon, contentDescription = null)
            Text(section.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            if (!section.available) {
                Surface(shape = RoundedCornerShape(6.dp), border = BorderStroke(1.dp, Color.Black), color = Color.White) {
                    Box(Modifier.padding(horizontal = 4.dp)) {
                        Text("Next", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
