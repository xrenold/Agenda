package app.pane.agenda.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.runtime.getValue
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

val colors: ColorScheme @Composable get() = MaterialTheme.colorScheme

/**
 * The main screens' header: date line, title, bell and settings, and the Today / Tasks / Calendar
 * switch. It stays put while the pages slide under it. [collapse] (0 to 1) shrinks the title
 * into a compact bar as the content scrolls up; the switch stays pinned.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FixedHeader(
    overline: String,
    title: String,
    page: Int,
    collapse: Float,
    onPage: (Int) -> Unit,
    onNotifications: () -> Unit,
    onSettings: () -> Unit,
) {
    val f = collapse.coerceIn(0f, 1f)
    Column(Modifier.background(colors.surface).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                if (f < 0.99f) {
                    Text(
                        overline, style = Type.overline, color = colors.onSurfaceVariant.copy(alpha = 1f - f),
                        modifier = Modifier.height((20 * (1f - f)).dp),
                    )
                }
                androidx.compose.animation.Crossfade(targetState = title, label = "title") { t ->
                    Text(
                        t,
                        style = Type.display.copy(
                            fontSize = androidx.compose.ui.unit.lerp(Type.display.fontSize, Type.title.fontSize, f),
                            lineHeight = androidx.compose.ui.unit.lerp(Type.display.lineHeight, Type.title.lineHeight, f),
                        ),
                        color = colors.onSurface,
                        maxLines = 1,
                    )
                }
            }
            IconButton(onClick = onNotifications) {
                Icon(Icons.Rounded.Notifications, "Notifications", tint = colors.onSurfaceVariant)
            }
            IconButton(onClick = onSettings) {
                Icon(Icons.Rounded.Settings, "Settings", tint = colors.onSurfaceVariant)
            }
        }
        val tabs = listOf("Today", "Tasks", "Calendar")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = (16 - 8 * f).dp)) {
            tabs.forEachIndexed { i, label ->
                SegmentedButton(
                    selected = page == i,
                    onClick = { onPage(i) },
                    shape = SegmentedButtonDefaults.itemShape(index = i, count = tabs.size),
                    label = { Text(label, style = Type.label) },
                )
            }
        }
    }
}

/** Tonal 24dp card with an optional heading: icon, title, count. */
@Composable
fun SectionCard(
    title: String?,
    icon: ImageVector? = null,
    count: Int? = null,
    error: Boolean = false,
    action: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val bg = if (error) colors.errorContainer.copy(alpha = 0.45f) else colors.surfaceContainer
    Column(
        modifier
            .fillMaxWidth()
            .background(bg, RoundedCornerShape(24.dp))
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)
    ) {
        if (title != null) {
            Row(Modifier.defaultMinSize(minHeight = 36.dp), verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(icon, null, tint = if (error) colors.error else colors.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(title, style = Type.section, color = if (error) colors.error else colors.onSurface)
                if (count != null) {
                    Spacer(Modifier.width(8.dp))
                    CountBadge(count, error)
                }
                Spacer(Modifier.weight(1f))
                action?.invoke()
            }
        }
        content()
    }
}

@Composable
fun CountBadge(count: Int, error: Boolean = false) {
    Box(
        Modifier
            .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
            .background(if (error) colors.error else colors.surfaceContainerHighest, CircleShape)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(count.toString(), style = Type.tiny, color = if (error) colors.onError else colors.onSurfaceVariant)
    }
}

/** Round task checkbox: a 22dp circle in a 48dp target. */
@Composable
fun RoundCheck(checked: Boolean, label: String, error: Boolean = false, onPrimary: Boolean = false, onToggle: () -> Unit) {
    val ring = when {
        error -> colors.error
        onPrimary -> colors.onPrimaryContainer
        else -> colors.onSurfaceVariant
    }
    // Tapping fills the circle with a little bounce first, then the task is ticked off.
    var ticking by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val shown = checked || ticking
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (ticking) 1.25f else 1f,
        androidx.compose.animation.core.spring(dampingRatio = 0.35f, stiffness = 600f), label = "tick",
    )
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Box(
        Modifier
            .size(48.dp)
            .clickable(role = Role.Checkbox) {
                if (checked) onToggle() else if (!ticking) {
                    ticking = true
                    scope.launch {
                        kotlinx.coroutines.delay(260)
                        onToggle()
                        kotlinx.coroutines.delay(400)
                        ticking = false
                    }
                }
            }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(22.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .then(
                    if (shown) Modifier.background(colors.primary, CircleShape)
                    else Modifier.border(2.dp, ring, CircleShape)
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (shown) Icon(Icons.Rounded.Check, null, tint = colors.onPrimary, modifier = Modifier.size(16.dp))
        }
    }
}

/** The filled error pill for overdue labels: "↺ Yesterday". */
@Composable
fun LatePill(text: String, icon: ImageVector) {
    Row(
        Modifier
            .height(24.dp)
            .background(colors.error, CircleShape)
            .padding(start = 6.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, tint = colors.onError, modifier = Modifier.size(16.dp))
        Text(text, style = Type.smallBold, color = colors.onError)
    }
}

/** Small circle dot for important tasks and calendars. */
@Composable
fun Dot(color: Color, size: Int = 8) {
    Box(Modifier.size(size.dp).background(color, CircleShape))
}

/** A row in a sheet or settings: icon, title, subtitle, and something at the end. */
@Composable
fun ListRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .defaultMinSize(minHeight = 56.dp)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.body, color = colors.onSurface)
            if (subtitle != null) Text(subtitle, style = Type.small, color = colors.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}


/** A one-time tip: shown until you tap "Got it". */
@Composable
fun Tip(prefs: app.pane.agenda.data.Prefs, key: String, text: String, modifier: Modifier = Modifier) {
    var seen by androidx.compose.runtime.remember(key) { androidx.compose.runtime.mutableStateOf(prefs.tipSeen(key)) }
    if (seen) return
    Row(
        modifier
            .fillMaxWidth()
            .background(colors.tertiaryContainer, RoundedCornerShape(16.dp))
            .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Lightbulb, null, tint = colors.onTertiaryContainer, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = Type.small, color = colors.onTertiaryContainer, modifier = Modifier.weight(1f))
        androidx.compose.material3.TextButton(onClick = { prefs.markTip(key); seen = true }) {
            Text("Got it", style = Type.label, color = colors.onTertiaryContainer)
        }
    }
}
