package com.nexusstream.app.ui.components

import android.content.Context
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.nexusstream.app.ui.theme.GlassMotion
import com.nexusstream.app.ui.theme.ThemeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Short messages about what just happened ("Removed from Watch later"), with a button to take it
 * back where that is possible. One shows at a time and the newest wins. Call from the main thread.
 *
 * A notice is drawn in the app's own window, so it can't be seen above a bottom sheet or dialog that
 * stays open: use a toast there.
 */
object Notices {
    class Notice(val text: String, val action: String?, val onAction: () -> Unit)

    internal val current = MutableStateFlow<Notice?>(null)

    /** Whether a [NoticeHost] is on screen. Without one (TV, app in the background) a toast is used. */
    internal var hosted = false

    fun show(context: Context, text: String, action: String? = null, onAction: () -> Unit = {}) {
        if (hosted) current.value = Notice(text, action, onAction)
        else runCatching { Toast.makeText(context.applicationContext, text, Toast.LENGTH_SHORT).show() }
    }

    /** "[text]" with an Undo button that runs [undo]. */
    fun undo(context: Context, text: String, undo: () -> Unit) = show(context, text, "Undo", undo)

    internal fun dismiss(notice: Notice) {
        current.compareAndSet(notice, null)
    }
}

/** Room to leave under a notice for the dock's rows that are showing. */
internal fun noticeClearance(tabs: Boolean, nowPlaying: Boolean): androidx.compose.ui.unit.Dp {
    val rows = (if (tabs) DOCK_TABS_HEIGHT else 0.dp) + (if (nowPlaying) DOCK_PLAYER_HEIGHT + 2.dp else 0.dp)
    return if (rows == 0.dp) 8.dp else rows + DOCK_INSET
}

private const val NOTICE_MS = 2_600
private const val NOTICE_WITH_ACTION_MS = 5_500

/** Shows [Notices] in the app's own style, rising from where the dock is. */
@Composable
fun NoticeHost(modifier: Modifier = Modifier) {
    LifecycleStartEffect(Unit) {
        Notices.hosted = true
        onStopOrDispose {
            Notices.hosted = false
            Notices.current.value = null
        }
    }
    val notice by Notices.current.collectAsState()
    val context = LocalContext.current
    LaunchedEffect(notice) {
        val shown = notice ?: return@LaunchedEffect
        val wanted = if (shown.action != null) NOTICE_WITH_ACTION_MS else NOTICE_MS
        // People who asked Android for more time to read or act get it.
        val time = if (android.os.Build.VERSION.SDK_INT >= 29) {
            context.getSystemService(AccessibilityManager::class.java)?.getRecommendedTimeoutMillis(
                wanted,
                AccessibilityManager.FLAG_CONTENT_TEXT or
                    if (shown.action != null) AccessibilityManager.FLAG_CONTENT_CONTROLS else 0
            ) ?: wanted
        } else wanted
        delay(time.toLong())
        Notices.dismiss(shown)
    }
    AnimatedContent(
        targetState = notice,
        modifier = modifier,
        contentAlignment = Alignment.BottomCenter,
        transitionSpec = {
            (slideInVertically(GlassMotion.smooth()) { it / 2 } + fadeIn(GlassMotion.snappy()) +
                scaleIn(GlassMotion.smooth(), initialScale = 0.94f)) togetherWith
                (slideOutVertically(GlassMotion.smooth()) { it / 2 } + fadeOut(GlassMotion.snappy())) using
                // Unclipped, or the pill is cut off as the space it leaves closes.
                SizeTransform(clip = false)
        },
        label = "Notice"
    ) { shown -> if (shown != null) NoticePill(shown) }
}

@Composable
internal fun NoticePill(notice: Notices.Notice, modifier: Modifier = Modifier) {
    val palette = ThemeState.palette
    val shape = RoundedCornerShape(20.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .padding(horizontal = DOCK_INSET, vertical = 8.dp)
            .widthIn(max = 480.dp)
            .shadow(14.dp, shape)
            .clip(shape)
            // Solid: it can lie over a picture, a list or the player.
            .background(palette.chip)
            .border(1.dp, palette.divider, shape)
            .heightIn(min = 52.dp)
            .padding(start = 18.dp, end = if (notice.action == null) 18.dp else 6.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Text(
            notice.text,
            color = palette.text,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).padding(vertical = 10.dp)
        )
        if (notice.action != null) {
            Spacer(Modifier.width(10.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(role = Role.Button) {
                        Notices.dismiss(notice)
                        notice.onAction()
                    }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 14.dp)
            ) {
                Text(notice.action, color = OriginalColors.Accent, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
