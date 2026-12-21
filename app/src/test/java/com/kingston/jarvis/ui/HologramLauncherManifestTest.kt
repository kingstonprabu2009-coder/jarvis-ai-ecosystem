package com.kingston.jarvis.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class HologramLauncherManifestTest {
    private val androidNamespace = "http://schemas.android.com/apk/res/android"

    @Test
    fun mainActivityIsTheOnlyLauncherEntry() {
        val document = parseManifest()
        val activities = document.getElementsByTagName("activity")
        val launcherActivities = mutableListOf<String>()

        for (index in 0 until activities.length) {
            val activity = activities.item(index) as Element
            val activityName = activity.getAttributeNS(androidNamespace, "name")
            val filters = activity.getElementsByTagName("intent-filter")
            for (filterIndex in 0 until filters.length) {
                val filter = filters.item(filterIndex) as Element
                val actions = filter.getElementsByTagName("action")
                val categories = filter.getElementsByTagName("category")
                val hasMainAction = (0 until actions.length).any {
                    (actions.item(it) as Element).getAttributeNS(androidNamespace, "name") == "android.intent.action.MAIN"
                }
                val hasLauncherCategory = (0 until categories.length).any {
                    (categories.item(it) as Element).getAttributeNS(androidNamespace, "name") == "android.intent.category.LAUNCHER"
                }
                if (hasMainAction && hasLauncherCategory) launcherActivities += activityName
            }
        }

        assertEquals(listOf(".MainActivity"), launcherActivities)
    }

    @Test
    fun hologramDashboardIsInAppOnlyAndSharesTheCallingTask() {
        val document = parseManifest()
        val activities = document.getElementsByTagName("activity")
        var dashboard: Element? = null
        for (index in 0 until activities.length) {
            val activity = activities.item(index) as Element
            if (activity.getAttributeNS(androidNamespace, "name") == ".ui.HologramDashboardActivity") {
                dashboard = activity
                break
            }
        }

        assertNotNull("HologramDashboardActivity must remain declared", dashboard)
        val entry = dashboard!!
        assertEquals("false", entry.getAttributeNS(androidNamespace, "exported"))
        assertEquals("singleTop", entry.getAttributeNS(androidNamespace, "launchMode"))
        assertEquals("", entry.getAttributeNS(androidNamespace, "taskAffinity"))
        assertFalse("Dashboard must not expose a launcher filter", entry.getElementsByTagName("intent-filter").length > 0)
    }

    @Test
    fun mainActivityProvidesAnExplicitInAppDashboardRoute() {
        val candidates = listOf(
            File("src/main/java/com/kingston/jarvis/MainActivity.kt"),
            File("app/src/main/java/com/kingston/jarvis/MainActivity.kt"),
        )
        val source = candidates.firstOrNull { it.isFile }?.readText()
        assertNotNull("MainActivity source must be available to JVM tests", source)
        assertTrue(source!!.contains("Modifier.testTag(\"open_hologram_hud\")"))
        assertTrue(source.contains("Intent(context,com.kingston.jarvis.ui.HologramDashboardActivity::class.java)"))
    }

    private fun parseManifest(): org.w3c.dom.Document {
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml"),
        )
        val manifest = candidates.firstOrNull { it.isFile }
        assertTrue("AndroidManifest.xml must be available to JVM tests", manifest != null)
        return DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(manifest!!)
    }
}
