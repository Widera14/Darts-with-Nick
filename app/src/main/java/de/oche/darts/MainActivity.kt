package de.oche.darts

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.os.Bundle
import android.util.Size
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {

    private val vm: DartsViewModel by viewModels()
    private var camera: Camera? = null
    private lateinit var executor: ExecutorService
    private var cameraStarted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        executor = Executors.newSingleThreadExecutor()
        vm.lockExposure = { lock -> setExposureLock(lock) }
        setContent {
            OcheTheme {
                App(vm, onCameraPermission = { startCamera() })
            }
        }
    }

    private fun startCamera() {
        if (cameraStarted) return
        cameraStarted = true
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val selector = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(Size(1920, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                )
                .build()
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(selector)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(executor, vm.analyzer)
            provider.unbindAll()
            camera = provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, analysis)
            readFocalRatio()
        }, ContextCompat.getMainExecutor(this))
    }

    /** Focal length relative to the long sensor side; lets the detector reconstruct the camera pose exactly. */
    @androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
    private fun readFocalRatio() {
        val c = camera ?: return
        try {
            val info = Camera2CameraInfo.from(c.cameraInfo)
            val focal = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: return
            val sensor = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: return
            val long = maxOf(sensor.width, sensor.height)
            if (focal > 0f && long > 0f) vm.detector.focalRatio = (focal / long).toDouble()
        } catch (e: Exception) {
            // unknown: the detector estimates the focal length itself
        }
    }

    @androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
    private fun setExposureLock(lock: Boolean) {
        val c = camera ?: return
        val options = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, lock)
            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, lock)
            .build()
        Camera2CameraControl.from(c.cameraControl).setCaptureRequestOptions(options)
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }
}
