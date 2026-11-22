package com.ulpgc.tripping.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.ulpgc.tripping.R
import com.ulpgc.tripping.ui.theme.Cream
import com.ulpgc.tripping.ui.theme.PAMNTheme
import kotlinx.coroutines.launch

/**
 * One page of the onboarding tour.
 *
 * @param image screenshot of the app, or null for the welcome page, which
 *   shows the logo instead.
 * @param imageDescription what the screenshot shows, for TalkBack.
 * @param asksForNotifications true shows "Turn on notifications" below the
 *   text (or a note that they are already on).
 */
data class OnboardingPage(
    @StringRes val title: Int,
    @StringRes val body: Int,
    @DrawableRes val image: Int? = null,
    @StringRes val imageDescription: Int? = null,
    val asksForNotifications: Boolean = false
)

/** The pages of the tour, in order. Screenshots are taken from the real app. */
val onboardingPages = listOf(
    OnboardingPage(
        title = R.string.onboarding_welcome_title,
        body = R.string.onboarding_welcome_body
    ),
    OnboardingPage(
        title = R.string.onboarding_map_title,
        body = R.string.onboarding_map_body,
        image = R.drawable.onboarding_map,
        imageDescription = R.string.onboarding_map_image
    ),
    OnboardingPage(
        title = R.string.onboarding_add_title,
        body = R.string.onboarding_add_body,
        image = R.drawable.onboarding_add,
        imageDescription = R.string.onboarding_add_image
    ),
    OnboardingPage(
        title = R.string.onboarding_feed_title,
        body = R.string.onboarding_feed_body,
        image = R.drawable.onboarding_feed,
        imageDescription = R.string.onboarding_feed_image
    ),
    OnboardingPage(
        title = R.string.onboarding_privacy_title,
        body = R.string.onboarding_privacy_body,
        image = R.drawable.onboarding_privacy,
        imageDescription = R.string.onboarding_privacy_image
    ),
    OnboardingPage(
        title = R.string.onboarding_activity_title,
        body = R.string.onboarding_activity_body,
        image = R.drawable.onboarding_activity,
        imageDescription = R.string.onboarding_activity_image,
        asksForNotifications = true
    )
)

/**
 * Onboarding tour: a swipeable introduction to the main features.
 *
 * It is shown once, before Login / Register on the first launch, and can be
 * opened again from Settings ([isReplay]). The screen only keeps the pager
 * position; where each button leads is decided by the caller.
 *
 * - First launch: "Skip" (top right) and "I already have an account" call
 *   [onLogin]; "Create account" on the last page calls [onCreateAccount].
 * - Replay: "Close" (top right) and "Done" on the last page call [onClose].
 *
 * Back goes to the previous page; on the first page it is left to the
 * caller (exit dialog on first launch, back to Settings on a replay).
 *
 * The notifications page offers "Turn on notifications"
 * ([onEnableNotifications]) while [notificationsEnabled] is false. This is
 * where the app asks for the permission, instead of a dialog popping up on
 * its own after the first login.
 */
@Composable
fun OnboardingScreen(
    isReplay: Boolean,
    onLogin: () -> Unit,
    onCreateAccount: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    notificationsEnabled: Boolean = false,
    onEnableNotifications: () -> Unit = {},
    pages: List<OnboardingPage> = onboardingPages,
    initialPage: Int = 0
) {
    val pagerState = rememberPagerState(initialPage = initialPage) { pages.size }
    val scope = rememberCoroutineScope()
    val isLastPage = pagerState.currentPage == pages.lastIndex

    BackHandler(enabled = pagerState.currentPage > 0) {
        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Skip / Close, top right. Hidden on the last page, where the
        // buttons below end the tour; the row keeps its height so the
        // pages do not jump.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            if (!isLastPage) {
                TextButton(onClick = if (isReplay) onClose else onLogin) {
                    Text(stringResource(if (isReplay) R.string.action_close else R.string.onboarding_skip))
                }
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { index ->
            OnboardingPageContent(
                page = pages[index],
                notificationsEnabled = notificationsEnabled,
                onEnableNotifications = onEnableNotifications
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PageIndicator(pagerState = pagerState, pageCount = pages.size)
            Button(
                onClick = {
                    when {
                        !isLastPage -> scope.launch {
                            pagerState.animateScrollToPage(pagerState.currentPage + 1)
                        }
                        isReplay -> onClose()
                        else -> onCreateAccount()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(
                    stringResource(
                        when {
                            !isLastPage -> R.string.onboarding_next
                            isReplay -> R.string.onboarding_done
                            else -> R.string.register_submit
                        }
                    )
                )
            }
            // Same height on every page, so "Next" does not move when the
            // second button appears on the last page.
            Box(modifier = Modifier.fillMaxWidth().height(48.dp)) {
                if (isLastPage && !isReplay) {
                    TextButton(onClick = onLogin, modifier = Modifier.fillMaxSize()) {
                        Text(stringResource(R.string.onboarding_have_account))
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingPageContent(
    page: OnboardingPage,
    notificationsEnabled: Boolean,
    onEnableNotifications: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // The visual takes the free height and shrinks first on small
        // screens or with a large font scale.
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            if (page.image != null) {
                Screenshot(image = page.image, description = page.imageDescription?.let { stringResource(it) })
            } else {
                WelcomeLogo()
            }
        }
        // Room for a title and three lines of text, so the screenshot and
        // the title stay in place while swiping between pages with shorter
        // or longer texts. Larger font scales simply grow past it.
        Column(
            modifier = Modifier.heightIn(min = 120.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(page.title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = stringResource(page.body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (page.asksForNotifications) {
                NotificationsChoice(
                    enabled = notificationsEnabled,
                    onEnable = onEnableNotifications,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

/**
 * "Turn on notifications" while they are off; once they are on, a short
 * confirmation in its place, so the page shows what the choice did.
 */
@Composable
private fun NotificationsChoice(
    enabled: Boolean,
    onEnable: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (enabled) {
        Row(
            modifier = modifier.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = stringResource(R.string.onboarding_notifications_on),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
    } else {
        OutlinedButton(
            onClick = onEnable,
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Icon(imageVector = Icons.Outlined.NotificationsActive, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.onboarding_turn_on_notifications))
        }
    }
}

/** A screenshot of the app in a rounded frame with a soft shadow. */
@Composable
private fun Screenshot(@DrawableRes image: Int, description: String?) {
    val shape = RoundedCornerShape(16.dp)
    // Coil decodes off the main thread and downsamples to the frame size.
    AsyncImage(
        model = image,
        contentDescription = description,
        contentScale = ContentScale.Crop,
        alignment = Alignment.TopCenter,
        modifier = Modifier
            .fillMaxHeight()
            .aspectRatio(SCREENSHOT_ASPECT_RATIO, matchHeightConstraintsFirst = true)
            .shadow(elevation = 10.dp, shape = shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
    )
}

/** The app icon (logo on the cream brand background) and the wordmark. */
@Composable
private fun WelcomeLogo() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        val shape = RoundedCornerShape(36.dp)
        Box(
            modifier = Modifier
                .size(160.dp)
                .shadow(elevation = 10.dp, shape = shape)
                .clip(shape)
                // The brand background of the launcher icon, also in the
                // dark theme, so the logo looks like the icon on the
                // home screen.
                .background(Cream)
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = stringResource(R.string.cd_logo),
                modifier = Modifier
                    .fillMaxSize()
                    .scale(LOGO_SCALE)
            )
        }
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

/** Dots for the pages; read by TalkBack as "Page x of y". */
@Composable
private fun PageIndicator(pagerState: PagerState, pageCount: Int) {
    val current = pagerState.currentPage
    val description = stringResource(R.string.cd_page_of, current + 1, pageCount)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(20.dp)
            .semantics { contentDescription = description },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(pageCount) { index ->
            val selected = index == current
            val width by animateDpAsState(if (selected) 22.dp else 8.dp, label = "dotWidth")
            val color by animateColorAsState(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline,
                label = "dotColor"
            )
            if (index > 0) Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .height(8.dp)
                    .width(width)
                    .clip(RoundedCornerShape(4.dp))
                    .background(color)
            )
        }
    }
}

/**
 * Width / height of the screenshots: 720 x 1516 px, taken on a 1080 x 2400
 * screen with the status bar and the gesture bar cut off.
 */
private const val SCREENSHOT_ASPECT_RATIO = 720f / 1516f

/**
 * The launcher foreground leaves a margin around the logo (the adaptive
 * icon safe zone is 72 of 108 dp), so it is drawn larger to fill the tile
 * like the icon on the home screen.
 */
private const val LOGO_SCALE = 108f / 72f

@Preview(showBackground = true, heightDp = 760)
@Composable
private fun OnboardingWelcomePreview() {
    PAMNTheme {
        OnboardingScreen(isReplay = false, onLogin = {}, onCreateAccount = {}, onClose = {})
    }
}

@Preview(showBackground = true, heightDp = 760)
@Composable
private fun OnboardingLastPagePreview() {
    PAMNTheme {
        OnboardingScreen(
            isReplay = false,
            onLogin = {},
            onCreateAccount = {},
            onClose = {},
            initialPage = onboardingPages.lastIndex
        )
    }
}

@Preview(showBackground = true, heightDp = 760)
@Composable
private fun OnboardingLastPageNotificationsOnPreview() {
    PAMNTheme {
        OnboardingScreen(
            isReplay = true,
            onLogin = {},
            onCreateAccount = {},
            onClose = {},
            notificationsEnabled = true,
            initialPage = onboardingPages.lastIndex
        )
    }
}

@Preview(showBackground = true, heightDp = 760)
@Composable
private fun OnboardingReplayDarkPreview() {
    PAMNTheme(darkTheme = true) {
        OnboardingScreen(
            isReplay = true,
            onLogin = {},
            onCreateAccount = {},
            onClose = {},
            initialPage = 1
        )
    }
}
