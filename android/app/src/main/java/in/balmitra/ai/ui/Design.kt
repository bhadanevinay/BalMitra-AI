package `in`.balmitra.ai.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import `in`.balmitra.ai.R

val Background = Color(0xFFF5F2FF)
val Purple = Color(0xFF7655E8)
val DeepPurple = Color(0xFF5938BF)
val Ink = Color(0xFF211B35)
val Muted = Color(0xFF625D73)
val Lavender = Color(0xFFE8DFFF)
val Mint = Color(0xFFDDF3D3)
val Peach = Color(0xFFFFE5D5)
val Sky = Color(0xFFDCEEFF)
val Pink = Color(0xFFFADCE9)
val Butter = Color(0xFFFFF0C2)
val Green = Color(0xFF387A36)

@Composable
fun BalMitraTheme(language: String, content: @Composable () -> Unit) {
    val font = if (language == "en") {
        FontFamily(Font(R.font.nunito, FontWeight.Normal), Font(R.font.nunito_bold, FontWeight.Bold), Font(R.font.nunito_extra, FontWeight.ExtraBold))
    } else {
        FontFamily(Font(R.font.noto_devanagari, FontWeight.Normal), Font(R.font.noto_devanagari_bold, FontWeight.Bold), Font(R.font.noto_devanagari_extra, FontWeight.ExtraBold))
    }
    val base = Typography()
    val typography = Typography(
        displaySmall = base.displaySmall.copy(fontFamily = font, fontWeight = FontWeight.ExtraBold),
        headlineLarge = base.headlineLarge.copy(fontFamily = font, fontWeight = FontWeight.ExtraBold),
        headlineMedium = base.headlineMedium.copy(fontFamily = font, fontWeight = FontWeight.ExtraBold),
        headlineSmall = base.headlineSmall.copy(fontFamily = font, fontWeight = FontWeight.Bold),
        titleLarge = base.titleLarge.copy(fontFamily = font, fontWeight = FontWeight.Bold),
        titleMedium = base.titleMedium.copy(fontFamily = font, fontWeight = FontWeight.Bold),
        titleSmall = base.titleSmall.copy(fontFamily = font, fontWeight = FontWeight.Bold),
        bodyLarge = base.bodyLarge.copy(fontFamily = font, lineHeight = 26.sp),
        bodyMedium = base.bodyMedium.copy(fontFamily = font, lineHeight = 22.sp),
        bodySmall = base.bodySmall.copy(fontFamily = font),
        labelLarge = base.labelLarge.copy(fontFamily = font, fontWeight = FontWeight.Bold),
        labelMedium = base.labelMedium.copy(fontFamily = font),
        labelSmall = base.labelSmall.copy(fontFamily = font),
    )
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = DeepPurple,
            onPrimary = Color.White,
            primaryContainer = Lavender,
            onPrimaryContainer = Ink,
            background = Background,
            surface = Color.White,
            onSurface = Ink,
            onBackground = Ink,
            onSurfaceVariant = Muted,
            secondary = Green,
            secondaryContainer = Mint,
            error = Color(0xFFB42338),
        ),
        typography = typography,
        content = content,
    )
}

@Composable
fun Art(name: String, modifier: Modifier = Modifier, description: String? = null) {
    val id = when (name) {
        "fox" -> R.drawable.art_fox
        "elephant" -> R.drawable.art_elephant
        "astronaut" -> R.drawable.art_astronaut
        "planet" -> R.drawable.art_planet
        "flask" -> R.drawable.art_flask
        "camera" -> R.drawable.art_camera
        "microphone" -> R.drawable.art_microphone
        "blocks" -> R.drawable.art_blocks
        "bulb" -> R.drawable.art_bulb
        "water" -> R.drawable.art_water
        "leaf" -> R.drawable.art_leaf
        "book" -> R.drawable.art_book
        "star" -> R.drawable.art_star
        else -> R.drawable.art_owl
    }
    Image(painterResource(id), description, modifier)
}

@Composable
fun SoftCard(modifier: Modifier = Modifier, color: Color = Color.White, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Surface(modifier = modifier.animateContentSize(), shape = shape, color = color, shadowElevation = 3.dp, tonalElevation = 0.dp) {
        Column(Modifier.then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(18.dp), content = content)
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = Icons.AutoMirrored.Rounded.ArrowForward,
) {
    Button(
        onClick,
        modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp),
        enabled = enabled,
        shape = RoundedCornerShape(20.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, disabledContainerColor = Lavender),
        contentPadding = PaddingValues(0.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (enabled) Brush.linearGradient(listOf(Purple, DeepPurple)) else Brush.linearGradient(listOf(Lavender, Lavender)))
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, color = if (enabled) Color.White else Muted)
            if (icon != null) Icon(icon, null, Modifier.size(22.dp), tint = if (enabled) Color.White else Muted)
        }
    }
}

@Composable
fun PageTitle(title: String, subtitle: String? = null, back: (() -> Unit)? = null) {
    if (back != null) {
        IconButton(back, Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(Color.White)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back))
        }
    }
    Spacer(Modifier.height(16.dp))
    Text(title, style = MaterialTheme.typography.headlineLarge)
    if (subtitle != null) {
        Spacer(Modifier.height(8.dp))
        Text(subtitle, color = Muted, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun SectionTitle(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        if (action != null) TextButton(onAction) { Text(action) }
    }
}

@Composable
fun Pill(text: String, color: Color = Lavender) {
    Surface(shape = RoundedCornerShape(12.dp), color = color) {
        Text(text, Modifier.padding(horizontal = 12.dp, vertical = 7.dp), style = MaterialTheme.typography.labelMedium, color = Ink)
    }
}

@Composable
fun resourceError(key: String): String = stringResource(
    when (key) {
        "invalid_topic" -> R.string.invalid_topic
        "quota_reached" -> R.string.quota_reached
        "cooldown" -> R.string.cooldown
        "offline_clock" -> R.string.offline_clock
        "auth_missing" -> R.string.auth_missing
        "auth_cancelled" -> R.string.auth_cancelled
        "server_unreachable" -> R.string.server_unreachable
        "profile_limit" -> R.string.profile_limit
        "lesson_expired" -> R.string.lesson_expired
        "image_error" -> R.string.image_error
        "multiple_topics" -> R.string.multiple_topics
        "needs_clearer_image" -> R.string.needs_clearer_image
        "unsupported_topic" -> R.string.unsupported_topic
        "trusted_adult_support" -> R.string.trusted_adult_support
        "provider_rate_limited" -> R.string.provider_rate_limited
        "provider_unavailable" -> R.string.provider_unavailable
        else -> R.string.error_generic
    },
)

@Composable
fun languageName(language: String) = stringResource(
    when (language) {
        "hi" -> R.string.hindi
        "mr" -> R.string.marathi
        else -> R.string.english
    },
)

@Composable
fun subjectName(subject: String) = stringResource(
    when (subject) {
        "math" -> R.string.math
        "reading" -> R.string.reading
        else -> R.string.science
    },
)

fun topicArt(key: String) = when {
    key.startsWith("math") || key.contains("fraction") -> "blocks"
    key.startsWith("reading") -> "book"
    key.contains("solar") || key.contains("planet") -> "planet"
    key.contains("plant") -> "leaf"
    key.contains("water") -> "water"
    else -> "flask"
}
