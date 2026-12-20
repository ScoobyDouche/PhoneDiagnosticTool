package com.phonediagnostic

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Drives the real app on the phone through the main paths. */
@RunWith(AndroidJUnit4::class)
class NavigationTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun text(id: Int) = rule.activity.getString(id)

    private fun openMoreItem(id: Int) {
        rule.onNodeWithText(text(R.string.tab_more)).performClick()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText(text(id)))
        rule.onNodeWithText(text(id)).performClick()
    }

    @Test
    fun overviewShowsOnLaunch() {
        rule.onNodeWithText(text(R.string.quick_checkup)).assertExists()
    }

    @Test
    fun certificateScreenOpensAndGoesBack() {
        openMoreItem(R.string.more_certificate)
        rule.onNodeWithText(text(R.string.cert_create)).assertExists()
        rule.onNodeWithText(text(R.string.cert_verify_open)).assertExists()
        rule.activity.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.more_certificate)).assertExists()
    }

    @Test
    fun checkupOpens() {
        openMoreItem(R.string.more_checkup)
        rule.onNodeWithText(text(R.string.checkup_touch)).assertExists()
    }

    @Test
    fun newCheckupTestsOpen() {
        openMoreItem(R.string.more_checkup)
        for (id in listOf(R.string.checkup_drain, R.string.checkup_camera_back, R.string.checkup_wifi)) {
            rule.onNode(hasScrollAction()).performScrollToNode(hasText(text(id)))
            rule.onNodeWithText(text(id)).performClick()
            rule.waitForIdle()
            rule.onNodeWithText(text(R.string.checkup_skip), substring = true).assertExists()
            rule.activity.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.waitForIdle()
        }
        rule.onNode(hasScrollAction()).performScrollToNode(hasText(text(R.string.checkup_drain)))
        rule.onNodeWithText(text(R.string.checkup_drain)).performClick()
        rule.onNodeWithText(text(R.string.checkup_drain_start)).assertExists()
    }

    @Test
    fun everyMainTabOpens() {
        for (tab in listOf(R.string.tab_cpu, R.string.tab_battery, R.string.tab_sensors, R.string.tab_more, R.string.tab_overview)) {
            rule.onNodeWithText(text(tab)).performClick()
            rule.waitForIdle()
        }
    }
}
