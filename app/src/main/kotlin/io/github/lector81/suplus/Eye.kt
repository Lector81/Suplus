package io.github.lector81.suplus

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import io.github.lector81.suplus.core.Motion

/**
 * Przednia kamera panelu przygaszonego albo tuz przed przygaszeniem. Z malych klatek zostaja tylko srednie jasnosci pol,
 * porownywane w pamieci. Nic nie jest zapisywane ani wysylane. onMotion przychodzi z watku kamery.
 */
class Eye(private val context: Context, private val onMotion: () -> Unit) {
    private var run: Run? = null
    val running get() = run != null

    fun start(level: Int) {
        if (run == null) run = Run(level).also { it.start() }
    }

    /** Ekran zmienil jasnosc i oswietla pokoj inaczej: ustal tlo od nowa. */
    fun settle() { run?.settle() }

    fun stop() {
        run?.stop()
        run = null
    }

    private inner class Run(level: Int) : CameraDevice.StateCallback() {
        private val manager = context.getSystemService(CameraManager::class.java)
        private val thread = HandlerThread("kamera").apply { start() }
        private val handler = Handler(thread.looper)
        private val motion = Motion(level)
        private var device: CameraDevice? = null
        private var reader: ImageReader? = null
        private var opening = false
        private var frameAt = 0L
        @Volatile private var stopped = false

        fun start() { handler.post(::open) }
        fun settle() { handler.post(motion::reset) }

        fun stop() {
            stopped = true
            handler.post { release(); finish() }
        }

        /** Watek konczy sie dopiero, gdy system odda kamere, ktora wlasnie otwieramy. Inaczej zostalaby zajeta. */
        private fun finish() { if (!opening) thread.quitSafely() }

        private fun release() {
            runCatching { device?.close() }
            runCatching { reader?.close() }
            device = null
            reader = null
        }

        /** Kamera zajeta przez inna aplikacje albo blad: probujemy pozniej. */
        private fun again(why: Any) {
            Log.w("Suplus", "kamera: $why")
            release()
            if (stopped) finish() else handler.postDelayed(::open, 30_000)
        }

        @SuppressLint("MissingPermission")                   // zgode sprawdza Panel
        private fun open() {
            if (stopped || opening || device != null) return
            try {
                val id = manager.cameraIdList.firstOrNull { manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT } ?: return
                opening = true
                manager.openCamera(id, this, handler)
            } catch (e: Exception) {
                opening = false
                again(e)
            }
        }

        override fun onOpened(camera: CameraDevice) {
            opening = false
            device = camera
            if (stopped) {
                release()
                return finish()
            }
            try {
                watch(camera)
            } catch (e: Exception) {
                again(e)
            }
        }

        override fun onDisconnected(camera: CameraDevice) = lost(camera, "zajeta")
        override fun onError(camera: CameraDevice, error: Int) = lost(camera, "blad $error")

        private fun lost(camera: CameraDevice, why: String) {
            opening = false
            runCatching { camera.close() }
            again(why)
        }

        @Suppress("DEPRECATION")                             // nowsze wywolanie jest dopiero od Androida 9
        private fun watch(camera: CameraDevice) {
            val info = manager.getCameraCharacteristics(camera.id)
            val sizes = info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)!!.getOutputSizes(ImageFormat.YUV_420_888)
            val size = sizes.filter { it.width >= 160 && it.height >= 120 }.minBy { it.width * it.height }
            val fps = info.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.minWithOrNull(compareBy({ it.upper }, { it.lower }))
            val r = ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 2)
            reader = r
            motion.reset()
            r.setOnImageAvailableListener(::look, handler)
            camera.createCaptureSession(listOf(r.surface), object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    if (stopped || device !== camera) return
                    try {
                        val q = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                        q.addTarget(r.surface)
                        if (fps != null) q.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fps)
                        session.setRepeatingRequest(q.build(), null, handler)
                    } catch (e: Exception) {
                        again(e)
                    }
                }

                override fun onConfigureFailed(session: CameraCaptureSession) = again("konfiguracja")
            }, handler)
        }

        private fun look(r: ImageReader) {
            if (stopped) return
            val image = runCatching { r.acquireLatestImage() }.getOrNull() ?: return
            val cells = image.use {
                val now = SystemClock.elapsedRealtime()
                if (now - frameAt < 250) return              // cztery klatki na sekunde wystarcza
                frameAt = now
                val y = it.planes[0]
                Motion.cells(y.buffer, it.width, it.height, y.rowStride)
            }
            if (motion.feed(cells)) {
                motion.reset()
                onMotion()
            }
        }
    }
}
