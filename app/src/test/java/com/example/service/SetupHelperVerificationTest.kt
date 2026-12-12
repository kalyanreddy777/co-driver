package com.example.service

import android.content.Context
import android.os.Build
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.ui.SetupChecklist
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SetupHelperVerificationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `unused app status distinguishes permission exemption from pause-if-unused and handles exceptions`() {
        assertEquals(
            UnusedAppStatus.PAUSED_IF_UNUSED,
            SetupHelper.evaluateUnusedAppStatus(sdkInt = 33, readAutoRevokeWhitelisted = { false })
        )
        assertEquals(
            UnusedAppStatus.EXEMPTED,
            SetupHelper.evaluateUnusedAppStatus(sdkInt = 33, readAutoRevokeWhitelisted = { true })
        )
        assertEquals(
            UnusedAppStatus.UNVERIFIABLE,
            SetupHelper.evaluateUnusedAppStatus(sdkInt = 33, readAutoRevokeWhitelisted = {
                throw UnsupportedOperationException("unavailable")
            })
        )
        assertEquals(
            UnusedAppStatus.UNVERIFIABLE,
            SetupHelper.evaluateUnusedAppStatus(sdkInt = 29, readAutoRevokeWhitelisted = { true })
        )
    }

    @Test
    fun `background run status respects OS restriction and rejects manual check when restricted`() {
        assertEquals(
            BackgroundRunStatus.RESTRICTED,
            SetupHelper.evaluateBackgroundRunStatus(
                isBackgroundRestricted = true,
                hasOemAutostartList = true,
                batteryUnrestricted = true
            )
        )
        assertEquals(
            BackgroundRunStatus.ENABLED,
            SetupHelper.evaluateBackgroundRunStatus(
                isBackgroundRestricted = false,
                hasOemAutostartList = false,
                batteryUnrestricted = true
            )
        )
        assertEquals(
            BackgroundRunStatus.UNVERIFIABLE,
            SetupHelper.evaluateBackgroundRunStatus(
                isBackgroundRestricted = false,
                hasOemAutostartList = true,
                batteryUnrestricted = true
            )
        )

        val restrictedManualState = SetupHelper.buildSetupState(
            accessibilityOn = true,
            batteryUnrestricted = true,
            notificationsOn = true,
            backgroundRunStatus = BackgroundRunStatus.RESTRICTED,
            autostartScreenOpened = true,
            manualAutostartConfirmed = true,
            unusedAppStatus = UnusedAppStatus.PAUSED_IF_UNUSED
        )
        assertFalse(restrictedManualState.autostartManuallyConfirmed)
        assertFalse(restrictedManualState.unusedAppPermissionExempted)

        val oemManualState = SetupHelper.buildSetupState(
            accessibilityOn = true,
            batteryUnrestricted = true,
            notificationsOn = true,
            backgroundRunStatus = BackgroundRunStatus.UNVERIFIABLE,
            autostartScreenOpened = true,
            manualAutostartConfirmed = true,
            unusedAppStatus = UnusedAppStatus.EXEMPTED
        )
        assertTrue(oemManualState.autostartManuallyConfirmed)
        assertTrue(oemManualState.unusedAppPermissionExempted)
    }

    @Test
    fun `SetupHelper read reflects Xiaomi OEM autostart as unverifiable and persists manual check`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val origManufacturer = Build.MANUFACTURER
        val origBrand = Build.BRAND
        ReflectionHelpers.setStaticField(Build::class.java, "MANUFACTURER", "Xiaomi")
        ReflectionHelpers.setStaticField(Build::class.java, "BRAND", "Redmi")
        try {
            SetupHelper.setAutostartManualConfirmation(ctx, false)
            val before = SetupHelper.read(ctx)
            assertFalse(before.accessibilityOn)
            assertEquals(BackgroundRunStatus.UNVERIFIABLE, before.backgroundRunStatus)
            assertFalse(before.autostartManuallyConfirmed)

            SetupHelper.setAutostartManualConfirmation(ctx, true)
            val after = SetupHelper.read(ctx)
            assertEquals(BackgroundRunStatus.UNVERIFIABLE, after.backgroundRunStatus)
            assertTrue(after.autostartManuallyConfirmed)
        } finally {
            ReflectionHelpers.setStaticField(Build::class.java, "MANUFACTURER", origManufacturer)
            ReflectionHelpers.setStaticField(Build::class.java, "BRAND", origBrand)
        }
    }

    @Test
    fun `SetupChecklist shows green verified badge only for verified states and distinct badges for exempted and manual check`() {
        composeTestRule.setContent {
            MyApplicationTheme {
                SetupChecklist(
                    state = SetupState(
                        accessibilityOn = false,
                        batteryUnrestricted = false,
                        notificationsOn = false,
                        backgroundRunStatus = BackgroundRunStatus.UNVERIFIABLE,
                        autostartManuallyConfirmed = true,
                        unusedAppStatus = UnusedAppStatus.EXEMPTED,
                        unusedAppPermissionExempted = true
                    ),
                    onAccessibility = {},
                    onAppInfo = {},
                    onBattery = {},
                    onAutostart = {},
                    onManualAutostartConfirm = {},
                    onUnusedApps = {},
                    onNotifications = {}
                )
            }
        }

        // Unverified / disabled items must never render an "Enabled" badge
        composeTestRule.onNodeWithText("Enabled").assertDoesNotExist()
        composeTestRule.onNodeWithText("Manual check").assertIsDisplayed()
        composeTestRule.onNodeWithText("Exempted").assertIsDisplayed()
        composeTestRule.onNodeWithText("Open").assertIsDisplayed()
    }
}
