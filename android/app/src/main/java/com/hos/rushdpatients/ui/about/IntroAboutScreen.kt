package com.hos.rushdpatients.ui.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp
import com.hos.rushdpatients.BuildConfig
import com.hos.rushdpatients.R
import com.hos.rushdpatients.ui.components.AppBrandMark
import com.hos.rushdpatients.ui.components.AppCard
import com.hos.rushdpatients.ui.components.AppText
import com.hos.rushdpatients.ui.components.AppTopBar
import com.hos.rushdpatients.ui.theme.UiLayout
import com.hos.rushdpatients.ui.theme.UiSize
import com.hos.rushdpatients.ui.theme.UiSpacing

/** Ordinary spaces between people allow wrapping; nonbreaking spaces keep each name together. */
internal fun testerNamesParagraph(names: Array<String>): String =
    names.joinToString("، ") { it.trim().replace(' ', '\u00A0') }

@Composable
fun IntroAboutScreen(
    splash: Boolean,
    onBack: (() -> Unit)? = null,
    onSplashPress: () -> Unit = {},
    onSplashRelease: () -> Unit = {}
) {
    if (splash) {
        SplashIntroScreen(onSkip = { onBack?.invoke() }, onPress = onSplashPress, onRelease = onSplashRelease)
        return
    }
    Scaffold(topBar = {
        AppTopBar(title = stringResource(R.string.about_page_title), onBack = { onBack?.invoke() })
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            AboutContent(subtitle = stringResource(R.string.about_subtitle), showVersion = true)
        }
    }
}

@Composable
internal fun AboutContent(
    subtitle: String,
    wordmarkModifier: Modifier = Modifier,
    creditsModifier: Modifier = Modifier,
    showVersion: Boolean = false
) {
    Column(
        Modifier.widthIn(max = UiLayout.aboutMaxWidth).fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = UiSpacing.aboutInset, vertical = UiSpacing.largeSection),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(UiSpacing.section)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(UiSpacing.small)
        ) {
            AppBrandMark(
                modifier = wordmarkModifier.widthIn(max = UiSize.aboutWordmark).semantics { heading() }
            )
            if (subtitle.isNotBlank()) {
                AppText(subtitle, style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        AboutCredits(creditsModifier)
        if (showVersion) AppVersion()
    }
}

@Composable
private fun AppVersion() {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(UiSpacing.small, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppText(stringResource(R.string.about_version_label), style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        AppText(BuildConfig.VERSION_NAME,
            style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Ltr),
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AboutCredits(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val cardInsets = Modifier.padding(horizontal = UiSpacing.largeSection, vertical = UiSpacing.section)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(UiSpacing.screen)) {
        AppCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer
            ),
            border = null
        ) {
            Column(cardInsets, verticalArrangement = Arrangement.spacedBy(UiSpacing.tiny)) {
                CreditTitle(stringResource(R.string.about_supervisor_role),
                    modifier = Modifier.semantics { heading() }, style = typography.labelLarge)
                CreditTitle(stringResource(R.string.about_supervisor_name), style = typography.titleLarge)
                AppText(stringResource(R.string.about_development_note), style = typography.bodySmall)
            }
        }
        AppCard(Modifier.fillMaxWidth()) {
            Column(cardInsets, verticalArrangement = Arrangement.spacedBy(UiSpacing.screen)) {
                val contributors = listOf(
                    stringResource(R.string.about_contributors_prefix),
                    testerNamesParagraph(stringArrayResource(R.array.about_technical_contributors))
                ).filter(String::isNotBlank).joinToString(" ")
                CreditSection(stringResource(R.string.about_technical_role), contributors)
                Divider(color = colors.outlineVariant)
                CreditSection(stringResource(R.string.about_original_role), stringResource(R.string.about_original_author_name))
                Divider(color = colors.outlineVariant)
                CreditSection(stringResource(R.string.about_testers_role),
                    testerNamesParagraph(stringArrayResource(R.array.about_testers)))
            }
        }
    }
}

@Composable
private fun CreditSection(title: String, names: String) {
    Column(verticalArrangement = Arrangement.spacedBy(UiSpacing.tiny)) {
        CreditTitle(title, modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        AppText(names, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CreditTitle(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val title = text.lineSequence().joinToString(" ")
    val directedStyle = style.copy(textDirection = TextDirection.ContentOrRtl)
    val measurer = rememberTextMeasurer()

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val availableWidth = constraints.maxWidth
        val fittedSize = (style.fontSize.value.toInt() downTo 11).firstOrNull { size ->
            measurer.measure(
                title, style = directedStyle.copy(fontSize = size.sp), softWrap = false, maxLines = 1
            ).size.width <= availableWidth
        }
        // Keep full text readable if even the smallest title cannot fit.
        AppText(
            title,
            modifier = modifier.fillMaxWidth(),
            style = fittedSize?.let { directedStyle.copy(fontSize = it.sp) } ?: directedStyle,
            softWrap = fittedSize == null,
            maxLines = if (fittedSize == null) Int.MAX_VALUE else 1
        )
    }
}
