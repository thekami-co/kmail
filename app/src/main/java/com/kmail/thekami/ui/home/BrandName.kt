package com.kmail.thekami.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kmail.thekami.R
import com.kmail.thekami.ui.components.SelectedAppIcon

/** The app name in the same flowing hand as the drawer, first letter in the brand teal. */
@Composable
fun BrandName(modifier: Modifier = Modifier, size: TextUnit = 32.sp) {
    val name = stringResource(R.string.app_name)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SelectedAppIcon(Modifier.size(30.dp))
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append(name.take(1)) }
                append(name.drop(1))
            },
            fontFamily = FontFamily.Cursive,
            fontWeight = FontWeight.Bold,
            fontSize = size,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
