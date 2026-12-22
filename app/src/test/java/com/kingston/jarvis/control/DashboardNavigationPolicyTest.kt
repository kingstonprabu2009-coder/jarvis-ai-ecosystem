package com.kingston.jarvis.control

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardNavigationPolicyTest {
    @Test fun onlyDashboardDestinationsAndExplicitNavigationLabelsAreAllowed() {
        listOf("Dashboard", "Professional dashboard", "Insights", "Analytics", "Statistics", "View insights").forEach {
            assertTrue("Dashboard target not recognized: $it", DashboardNavigationPolicy.isDashboardActionLabel(it))
        }
        listOf("Profile", "You", "Menu", "More", "Account", "Home", "Creator tools").forEach {
            assertTrue("Safe navigation label not recognized: $it", DashboardNavigationPolicy.isNavigationLabel(it))
        }
        listOf("Post", "Delete", "Follow", "Share", "Message", "Pay", "Send", "Confirm", "Buy", "Subscribe", "Like", "Comment", "Share insights", "Post analytics").forEach {
            assertFalse("Non-navigation action must never be allowlisted: $it", DashboardNavigationPolicy.isDashboardActionLabel(it) || DashboardNavigationPolicy.isNavigationLabel(it))
        }
    }


    @Test fun tamilDashboardAndNavigationLabelsRetainUnicodeCombiningMarks() {
        listOf("டாஷ்போர்டு", "டேஷ்போர்டு", "நுண்ணறிவு").forEach {
            assertTrue("Tamil dashboard target not recognized: $it", DashboardNavigationPolicy.isDashboardActionLabel(it))
            assertTrue("Tamil dashboard heading not recognized: $it", DashboardNavigationPolicy.hasDashboardHeading(it))
        }
        listOf("சுயவிவரம்", "முகப்பு", "பட்டியல்", "மேலும்", "கணக்கு").forEach {
            assertTrue("Tamil safe navigation label not recognized: $it", DashboardNavigationPolicy.isNavigationLabel(it))
        }
        assertFalse(DashboardNavigationPolicy.isDashboardActionLabel("பகிர் டாஷ்போர்டு"))
    }

    @Test fun dashboardHeadingMustBeVisibleInAccessibilityText() {
        assertTrue(DashboardNavigationPolicy.hasDashboardHeading("Profile\nProfessional dashboard\nViews"))
        assertTrue(DashboardNavigationPolicy.hasDashboardHeading("Account insights\nReach"))
        assertFalse(DashboardNavigationPolicy.hasDashboardHeading("Home\nReels\nMessages"))
        assertFalse(DashboardNavigationPolicy.hasDashboardHeading("Share insights"))
        assertFalse(DashboardNavigationPolicy.hasDashboardHeading("Share insights"))
    }
}
