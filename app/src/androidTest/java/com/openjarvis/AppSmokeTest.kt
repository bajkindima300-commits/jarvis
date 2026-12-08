package com.openjarvis

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ActivityScenario
import com.openjarvis.ui.MainActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.Assert.assertNotNull

@RunWith(AndroidJUnit4::class)
class AppSmokeTest {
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
