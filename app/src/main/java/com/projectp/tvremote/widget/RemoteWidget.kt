package com.projectp.tvremote.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionSendBroadcast
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.projectp.tvremote.AppContainer
import com.projectp.tvremote.MainActivity
import com.projectp.tvremote.R
import com.projectp.tvremote.TvRemoteApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Home-screen widget (4×1, resizable): Power, Vol −, Vol +, Play/Pause and Home for the last-used TV.
 * The TV's name sits above the buttons when tall enough, else as a compact label before them, else
 * (too narrow) a leading "open app" button takes its place — see [WidgetLayout]. Tapping the name opens
 * the app; with no paired TV the whole widget reads "Set up TV remote" and opens the app. Follows system
 * light/dark.
 */
class RemoteWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val names = tvNames(container(context))
        val initial = names.first()
        provideContent {
            val tvName by names.collectAsState(initial)
            GlanceTheme {
                WidgetContent(tvName)
            }
        }
    }

    companion object {
        /**
         * Re-renders placed widgets whenever the last-used TV (or its name) changes. A Glance session
         * ends shortly after rendering, so collecting inside [provideGlance] alone would leave the
         * widget stale after pairing or switching TV in the app. Call once per process.
         */
        fun refreshOnTvChange(context: Context, container: AppContainer) {
            val appContext = context.applicationContext
            // appScope has no CoroutineExceptionHandler, so nothing may escape this coroutine.
            container.appScope.launch {
                container.tvStore.lastUsed
                    .map { it?.name }
                    .retryWhen { cause, attempt ->
                        if (cause is CancellationException || cause !is Exception) return@retryWhen false
                        delay(minOf(1_000L * (attempt + 1), MAX_RETRY_DELAY_MS))
                        true
                    }
                    .distinctUntilChanged()
                    .drop(1) // the widget renders the current value itself
                    .collect {
                        try {
                            RemoteWidget().updateAll(appContext)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // Skip this refresh; the next change (or the next widget update) re-renders.
                        }
                    }
            }
        }

        private const val MAX_RETRY_DELAY_MS = 30_000L

        private fun container(context: Context): AppContainer =
            (context.applicationContext as TvRemoteApp).container

        /** Name of the last-used TV, or null when none is paired (or the store cannot be read). */
        private fun tvNames(container: AppContainer): Flow<String?> =
            container.tvStore.lastUsed
                .map { it?.name }
                .catch { if (it is Exception && it !is CancellationException) emit(null) else throw it }
                .distinctUntilChanged()
    }
}

class RemoteWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RemoteWidget()
}

@Composable
private fun WidgetContent(tvName: String?) {
    val context = LocalContext.current
    val root = GlanceModifier
        .fillMaxSize()
        .appWidgetBackground()
        .cornerRadius(16.dp)
        .background(GlanceTheme.colors.widgetBackground)
    val openApp = actionStartActivity<MainActivity>()
    if (tvName == null) {
        // Fits the smallest size (250 × 48 dp): one 14 sp line, no vertical padding.
        Box(
            modifier = root.clickable(openApp).padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = context.getString(R.string.widget_set_up),
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
        }
        return
    }
    val openAppLabel = context.getString(R.string.widget_open_app, tvName)
    val size = LocalSize.current
    val hPad = WidgetLayout.H_PADDING_DP.dp
    when (WidgetLayout.modeFor(size.width.value, size.height.value)) {
        WidgetMode.HEADER -> Column(
            modifier = root.padding(horizontal = hPad, vertical = WidgetLayout.HEADER_V_PADDING_DP.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = tvName,
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(WidgetLayout.HEADER_LINE_DP.dp)
                    .padding(horizontal = 8.dp)
                    .clickable(openApp)
                    .semantics { contentDescription = openAppLabel },
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                QuickKeys.widgetButtons.forEach { QuickKeyButton(it, GlanceModifier.defaultWeight()) }
            }
        }

        WidgetMode.INLINE_LABEL -> Row(
            modifier = root.padding(horizontal = hPad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The label takes whatever the five fixed 48 dp buttons leave (at least 56 dp) and ellipsises.
            Box(
                modifier = GlanceModifier
                    .defaultWeight()
                    .height(WidgetLayout.BUTTON_DP.dp)
                    .padding(start = 8.dp, end = 4.dp)
                    .clickable(openApp)
                    .semantics { contentDescription = openAppLabel },
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = tvName,
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
            QuickKeys.widgetButtons.forEach { QuickKeyButton(it, GlanceModifier.width(WidgetLayout.BUTTON_DP.dp)) }
        }

        // Too narrow for a label: six equal targets (≥ 40 dp wide at the 250 dp minimum, 48 dp tall),
        // a tonal "open app" button first, then the five keys. The TV name is only in its description.
        WidgetMode.COMPACT -> Row(
            modifier = root.padding(horizontal = hPad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OpenAppButton(
                label = context.getString(R.string.widget_open_app_compact, context.getString(R.string.app_name), tvName),
                widthModifier = GlanceModifier.defaultWeight(),
            )
            QuickKeys.widgetButtons.forEach { QuickKeyButton(it, GlanceModifier.defaultWeight()) }
        }
    }
}

/** Opens [MainActivity]; a remote glyph on a tonal pill so it reads differently from the plain key icons. */
@Composable
private fun OpenAppButton(label: String, widthModifier: GlanceModifier) {
    Box(
        modifier = widthModifier
            .height(WidgetLayout.BUTTON_DP.dp)
            .padding(horizontal = 2.dp, vertical = 4.dp)
            .clickable(actionStartActivity<MainActivity>())
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(20.dp)
                .background(GlanceTheme.colors.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_tile_remote),
                contentDescription = null, // announced via the button's semantics
                modifier = GlanceModifier.size(22.dp),
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer),
            )
        }
    }
}

@Composable
private fun QuickKeyButton(button: QuickButton, widthModifier: GlanceModifier) {
    val context = LocalContext.current
    val label = context.getString(button.labelRes)
    Box(
        modifier = widthModifier
            .height(WidgetLayout.BUTTON_DP.dp)
            .cornerRadius(24.dp)
            .clickable(actionSendBroadcast(QuickKeys.intent(context, button.keyCode)))
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(button.iconRes),
            contentDescription = null, // announced via the button's semantics
            modifier = GlanceModifier.size(24.dp),
            colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurface),
        )
    }
}
