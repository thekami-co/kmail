package com.kmail.thekami.ui.home

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.kmail.thekami.R

/** The app name in the same flowing hand as the drawer, first letter in the brand teal. */
@Composable
fun BrandName(modifier: Modifier = Modifier, size: TextUnit = 32.sp) {
    val name = stringResource(R.string.app_name)
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val teal = if (dark) Color(0xFF4DB6AC) else Color(0xFF00897B)
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = teal)) { append(name.take(1)) }
            append(name.drop(1))
        },
        modifier = modifier,
        fontFamily = FontFamily.Cursive,
        fontWeight = FontWeight.Bold,
        fontSize = size,
        color = MaterialTheme.colorScheme.onSurface,
    )
}
