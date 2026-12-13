package org.koitharu.kotatsu.main.ui.nav

import android.content.res.Configuration
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import org.koitharu.kotatsu.settings.compose.GoogleSans
import org.koitharu.kotatsu.settings.compose.kurohaTypography

/**
 * MaterialTheme wrapper for Compose subtrees hosted inside the existing View hierarchy, so they
 * inherit the colours and app-wide Pixel M3E Google Sans typography of whichever theme the user picked.
 */
@Composable
fun FloatingNavTheme(content: @Composable () -> Unit) {
	val context = LocalContext.current
	val isDark = (LocalConfiguration.current.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
		Configuration.UI_MODE_NIGHT_YES
	val scheme = remember(context, isDark) { composeColorSchemeFromTheme(context, isDark) }
	MaterialTheme(
		colorScheme = scheme,
		typography = kurohaTypography(GoogleSans),
		content = content,
	)
}
