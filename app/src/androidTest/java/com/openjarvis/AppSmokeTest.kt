package com.openjarvis

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ActivityScenario
import com.openjarvis.ui.MainActivity
import com.openjarvis.device.DeviceProfile
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue

@RunWith(AndroidJUnit4::class)
class AppSmokeTest {
    @Test
    fun deviceProfileDetectsRuntimeCapabilities() {
        val profile = DeviceProfile.detect(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        assertNotNull(profile.manufacturer)
        assertNotNull(profile.model)
        assertTrue(profile.androidSdk >= 26)
        assertTrue(profile.totalMemoryMb > 0)
        assertTrue(profile.recommendedMaxModelMb >= 0)
    }

    @Test
    fun mainActivityLaunchesAndRendersWindow() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull("Main activity window must be created", activity.window)
                assertNotNull("Main activity decor view must be created", activity.window.decorView)
            }
        }
    }
}
