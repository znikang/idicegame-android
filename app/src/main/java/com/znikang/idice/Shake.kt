package com.znikang.idice

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.sqrt

/** Fires [onShake] on a physical shake (debounced). Register in onResume, unregister in onPause. */
class ShakeDetector(context: Context, private val onMotion: (Float) -> Unit = {}, private val onShake: () -> Unit) : SensorEventListener {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accel: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var last = 0L

    fun start() { accel?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) } }
    fun stop() { sm.unregisterListener(this) }

    override fun onSensorChanged(e: SensorEvent) {
        val g = SensorManager.GRAVITY_EARTH
        val gForce = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]) / g
        onMotion(gForce)
        if (gForce > 2.3f) {
            val now = System.currentTimeMillis()
            if (now - last > 700) { last = now; onShake() }
        }
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
}
