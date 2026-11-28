package com.kmail.thekami.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kmail.thekami.R
import com.kmail.thekami.ui.components.AppIcons
import kotlin.math.abs

private val SEPARATORS = charArrayOf(',', ';', ' ', '\t', '\n')
private val EMAIL = Regex("^[^\\s@<>]+@[^\\s@<>]+\\.[^\\s@<>]+$")
private val AVATAR_COLORS = listOf(
    Color(0xFFE8710A), Color(0xFFC2185B), Color(0xFF1A73E8), Color(0xFF2E7D32), Color(0xFF7B1FA2), Color(0xFF00796B),
)

private fun addressOf(piece: String): String {
    val open = piece.lastIndexOf('<')
    val close = piece.lastIndexOf('>')
    return if (open in 0 until close) piece.substring(open + 1, close).trim() else piece.trim()
}

private fun nameOf(piece: String): String {
    val open = piece.lastIndexOf('<')
    val name = if (open > 0) piece.substring(0, open).trim().trim('"') else ""
    return name.ifEmpty { addressOf(piece) }
}

private fun joined(list: List<String>) = if (list.isEmpty()) "" else list.joinToString(", ") + ", "

/**
 * Addresses are chips, and the one being typed is plain text after them. The value is still one text
 * with commas, so everything else (suggestions, sending) keeps working. A comma, space or the keyboard's
 * next key turns the typed text into a chip.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecipientChips(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    onFocusChange: (Boolean) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val cut = value.lastIndexOfAny(SEPARATORS) + 1
    val committed = value.substring(0, cut)
    val token = value.substring(cut)
    val chips = remember(committed) { committed.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() } }

    FlowRow(
        modifier = modifier.padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        chips.forEachIndexed { index, piece ->
            RecipientChip(piece) { onChange(joined(chips.filterIndexed { i, _ -> i != index }) + token) }
        }
        BasicTextField(
            value = token,
            onValueChange = { new ->
                val last = new.lastOrNull()
                if (last != null && last in SEPARATORS) {
                    val piece = new.trim().trimEnd(',', ';')
                    if (piece.isNotEmpty()) onChange(committed + piece + ", ")
                } else {
                    onChange(committed + new)
                }
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
            cursorBrush = SolidColor(scheme.primary),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(onNext = {
                if (token.isNotBlank()) onChange(committed + token.trim() + ", ")
            }),
            modifier = Modifier.widthIn(min = 140.dp).onFocusChanged {
                if (!it.isFocused && token.isNotBlank()) onChange(committed + token.trim() + ", ")
                onFocusChange(it.isFocused)
            },
        )
    }
}

@Composable
private fun RecipientChip(piece: String, onRemove: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val address = remember(piece) { addressOf(piece) }
    val valid = remember(address) { EMAIL.matches(address) }
    val label = remember(piece) { nameOf(piece) }
    val tint = AVATAR_COLORS[abs(address.lowercase().hashCode()) % AVATAR_COLORS.size]
    Surface(
        shape = RoundedCornerShape(50),
        color = if (valid) scheme.surfaceContainerHigh else scheme.errorContainer,
    ) {
        Row(Modifier.height(36.dp).padding(start = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(26.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
                Text(
                    label.take(1).uppercase(),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (valid) scheme.onSurface else scheme.onErrorContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp).widthIn(max = 200.dp),
            )
            Box(
                Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    AppIcons.Close,
                    contentDescription = stringResource(R.string.compose_recipient_remove),
                    modifier = Modifier.size(16.dp),
                    tint = scheme.onSurfaceVariant,
                )
            }
        }
    }
}
