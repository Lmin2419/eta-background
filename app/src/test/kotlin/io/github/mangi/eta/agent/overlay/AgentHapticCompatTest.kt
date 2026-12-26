package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import io.github.mangi.eta.core.compat.defaultVibratorCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = Application::class)
class AgentHapticCompatTest {
    @Test fun longPressFallsBackToOneHeavyClickOnAndroid11() {
        val context = RuntimeEnvironment.getApplication()
        val vibrator = checkNotNull(context.getSystemService(Vibrator::class.java))
        assertSame(vibrator, context.defaultVibratorCompat())
        val motor = shadowOf(vibrator)
        motor.setHasVibrator(true)
        assertNull(AgentHapticFeedback.Type.LONG_PRESS.primitiveId)
        Settings.System.putInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1)
        AgentHapticFeedback.perform(context, AgentHapticFeedback.Type.LONG_PRESS)
        assertEquals(VibrationEffect.EFFECT_HEAVY_CLICK, motor.effectId)
        Settings.System.putInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 0)
        AgentHapticFeedback.perform(context, AgentHapticFeedback.Type.TAP)
        assertEquals(VibrationEffect.EFFECT_HEAVY_CLICK, motor.effectId)
    }
}
