package antoine.app

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** Whether betas are offered: as the installed version is, until the user says otherwise. */
class SettingsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    @After
    fun forget() {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().remove("betas").commit()
    }

    @Test
    fun anUntouchedSwitchFollowsTheInstalledVersion() {
        assertEquals(true, Settings(context, betasByDefault = true).betas)
        assertEquals(false, Settings(context, betasByDefault = false).betas)
    }

    @Test
    fun theUsersOwnChoiceStays() {
        Settings(context, betasByDefault = true).betas = false
        assertEquals(false, Settings(context, betasByDefault = true).betas)
        Settings(context, betasByDefault = false).betas = true
        assertEquals(true, Settings(context, betasByDefault = false).betas)
    }
}
