package com.conceptlab.app.room

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.ButtonChip
import com.pico.spatial.ui.design.Text

/** Cards are dark plates with a brass edge, labels small brass plaques: made of what stands on the table. */
internal val CREAM = Color(0xFFF6F0E6)
internal val AMBER = Color(0xFFFFC46B)
internal val WRONG = Color(0xFFFF9C8A)
private val ENGRAVED = Color(0xFF2B1C0A)
private val BRASS = Brush.linearGradient(listOf(Color(0xFFE9C684), Color(0xFFC7984E), Color(0xFFEBCB8C), Color(0xFFBE8D45)))

internal fun Modifier.plate() = RoundedCornerShape(26.dp).let { clip(it).background(Color(0xF01B1613)).border(2.dp, BRASS, it).padding(28.dp) }
internal fun Modifier.plaque() = RoundedCornerShape(10.dp).let { clip(it).background(BRASS).border(1.5.dp, Color(0x802B1C0A), it).padding(horizontal = 10.dp, vertical = 9.dp) }

@Composable
internal fun Line(text: String, size: Int, bold: Boolean = false, color: Color = CREAM) = Text(text, fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, color = color)

@Composable
internal fun Engraved(text: String, size: Int, bold: Boolean = false) = Text(text, fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium, color = ENGRAVED, textAlign = TextAlign.Center)

@Composable
internal fun Chip(name: String, enabled: Boolean = true, act: () -> Unit) = ButtonChip(label = { Text(name, fontSize = 19.sp, maxLines = 1) }, onClick = act, enabled = enabled)
