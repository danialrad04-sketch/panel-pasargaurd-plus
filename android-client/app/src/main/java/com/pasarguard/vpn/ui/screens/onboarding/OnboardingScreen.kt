package com.pasarguard.vpn.ui.screens.onboarding

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pasarguard.vpn.BrandConfig
import com.pasarguard.vpn.R
import com.pasarguard.vpn.ui.components.DeepSpaceBackground
import com.pasarguard.vpn.ui.components.GradientButton
import com.pasarguard.vpn.ui.theme.PasarGuardTheme
import com.pasarguard.vpn.ui.theme.rememberReduceMotion
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

private data class OnboardingSlide(val art: EntryScene, val titleRes: Int, val descRes: Int)

private val slides = listOf(
    OnboardingSlide(EntryScene.CORE, R.string.entry_intro_title, R.string.entry_intro_body),
    OnboardingSlide(EntryScene.ROUTE, R.string.entry_server_title, R.string.entry_server_body),
    OnboardingSlide(EntryScene.QUOTA, R.string.entry_usage_title, R.string.entry_usage_body)
)

@Composable
fun OnboardingScreen(onFinished: () -> Unit) {
    val pager = rememberPagerState(pageCount = { slides.size })
    val scope = rememberCoroutineScope()
    val reduced = rememberReduceMotion()
    val artHeight = (LocalConfiguration.current.screenHeightDp * .33f).dp.coerceIn(108.dp, 310.dp)
    val colors = PasarGuardTheme.colors
    val scheme = MaterialTheme.colorScheme

    DeepSpaceBackground {
        Column(
            modifier = Modifier.align(Alignment.Center)
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = BrandConfig.appName,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                    color = colors.textPrimary
                )
                TextButton(onClick = onFinished) {
                    Text(stringResource(R.string.onboarding_skip), color = colors.textSecondary)
                }
            }

            HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().weight(1f)) { page ->
                val slide = slides[page]
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    EntryArtwork(
                        slide.art,
                        Modifier.fillMaxWidth().height(artHeight).graphicsLayer {
                                val offset = (pager.currentPage - page) + pager.currentPageOffsetFraction
                                val shift = if (reduced) 0f else offset.coerceIn(-1f, 1f)
                                rotationY = shift * 28f
                                rotationZ = shift * 8f
                                cameraDistance = 16f * density
                                scaleX = 1f - .16f * shift.absoluteValue
                                scaleY = scaleX
                            }
                    )
                    Spacer(Modifier.height(20.dp))
                    Text(
                        stringResource(slide.titleRes),
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.textPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading() }
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(slide.descRes),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    )
                }
            }

            val progress = stringResource(R.string.entry_step, pager.currentPage + 1, slides.size)
            Row(
                Modifier.padding(vertical = 16.dp).semantics { contentDescription = progress },
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(slides.size) { i ->
                    val active = pager.currentPage == i
                    val length by animateDpAsState(if (active) 30.dp else 8.dp, tween(if (reduced) 0 else 240), label = "step length")
                    val color by animateColorAsState(
                        if (active) scheme.primary else scheme.onSurface.copy(alpha = .22f),
                        animationSpec = tween(if (reduced) 0 else 200), label = "step tint"
                    )
                    Box(Modifier.width(length).height(7.dp).clip(CircleShape).background(color))
                }
            }
            val isLast = pager.currentPage == slides.lastIndex
            GradientButton(
                text = stringResource(if (isLast) R.string.onboarding_get_started else R.string.onboarding_next),
                leadingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                enabled = !pager.isScrollInProgress,
                onClick = {
                    if (isLast) onFinished() else {
                        val target = (pager.currentPage + 1).coerceAtMost(slides.lastIndex)
                        scope.launch {
                            if (reduced) pager.scrollToPage(target) else pager.animateScrollToPage(target)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
