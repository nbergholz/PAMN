package com.ulpgc.tripping

import com.ulpgc.tripping.ui.screens.onboardingPages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for the first screen of the app and the onboarding pages. */
class OnboardingTest {

    @Test
    fun signedIn_startsOnMap_evenBeforeTheTour() {
        assertEquals(Routes.MAP, startDestinationOf(isLoggedIn = true, hasSeenOnboarding = false))
        assertEquals(Routes.MAP, startDestinationOf(isLoggedIn = true, hasSeenOnboarding = true))
    }

    @Test
    fun firstLaunch_signedOut_startsOnTour() {
        assertEquals(
            Routes.ONBOARDING,
            startDestinationOf(isLoggedIn = false, hasSeenOnboarding = false)
        )
    }

    @Test
    fun tourSeen_signedOut_startsOnLogin() {
        assertEquals(Routes.AUTH, startDestinationOf(isLoggedIn = false, hasSeenOnboarding = true))
    }

    @Test
    fun tour_hasSixPages_welcomeWithoutScreenshotFirst() {
        assertEquals(6, onboardingPages.size)
        assertNull(onboardingPages.first().image)
        // Every screenshot needs a description for TalkBack.
        onboardingPages.drop(1).forEach { page ->
            assertTrue(page.title, page.image != null && !page.imageDescription.isNullOrBlank())
        }
    }

    @Test
    fun tour_asksForNotificationsOnlyOnItsLastPage() {
        // The permission is asked at the end of the tour (or in Settings),
        // never by a dialog after the first login.
        assertEquals(
            listOf(onboardingPages.lastIndex),
            onboardingPages.indices.filter { onboardingPages[it].asksForNotifications }
        )
    }
}
