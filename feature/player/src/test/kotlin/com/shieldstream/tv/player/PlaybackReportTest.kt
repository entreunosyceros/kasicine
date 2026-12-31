package com.shieldstream.tv.player

import android.content.Context
import androidx.media3.common.PlaybackException
import org.robolectric.RuntimeEnvironment
import com.shieldstream.tv.domain.SettingsRepository
import com.shieldstream.tv.media.diagnostics.*
import com.shieldstream.tv.model.DeviceOptimization
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlaybackReportTest {
    @Test
    fun `report is opt in bounded local and omits arbitrary exception data`() = runBlocking {
        val ctx: Context = RuntimeEnvironment.getApplication()
        val settings = mockk<SettingsRepository> {
            every { lightweightUiEnabled } returns false
            every { deviceOptimization } returns flowOf(DeviceOptimization.AUTOMATIC)
        }
        val report = PlaybackReport(ctx, settings)
        report.clear()
        report.setEnabled(false)
        val session = DiagnosticSession()
        report.record(session, DiagnosticPhase.READY)
        val sensitive = "Bearer synthetic-password https://192.168.9.4/private?token=synthetic-token magnet:?xt=urn:btih:synthetic-infohash"
        val error = PlaybackException(sensitive, IllegalStateException(sensitive), PlaybackException.ERROR_CODE_DECODING_FAILED)
        report.record(session, DiagnosticPhase.ERROR, DiagnosticDetail.errorCode(error, false))
        val minimal = report.export()
        assertTrue(minimal.text.contains("code=4003"))
        assertFalse(minimal.text.contains("READY"))
        assertEquals(1, report.status.value.errors)
        assertTrue(report.setEnabled(true))
        report.record(session, DiagnosticPhase.ERROR, DiagnosticDetail.error(error, 0, 1, false, null, null, null, null))
        val detailed = report.export()
        assertTrue(detailed.text.contains("IllegalStateException"))
        assertTrue(detailed.text.contains("unknown"))
        for (secret in listOf("synthetic-password", "synthetic-token", "synthetic-infohash", "192.168.9.4", "private?token")) {
            assertFalse(detailed.text.contains(secret))
        }
        assertTrue(detailed.filename.matches(Regex("kasicine-diagnostico-\\d{8}-\\d{6}\\.txt")))
        val reopened = PlaybackReport(ctx, settings)
        assertTrue(reopened.export().text.contains("IllegalStateException"))
        assertTrue(reopened.enabled)
        assertTrue(reopened.clear())
        assertEquals(0, reopened.status.value.events)
        assertTrue(reopened.setEnabled(false))
    }
}
