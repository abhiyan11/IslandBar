package com.islandbar.app.ui.components

import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.islandbar.app.state.AppUsageState

/**
 * Live CameraX preview. COMPATIBLE mode renders into a TextureView so the pill's
 * backdrop blur can see the feed. The camera is bound to the lifecycle, so it closes
 * automatically (and the indicator clears) when the app goes to the background.
 */
@Composable
fun CameraPreview(modifier: Modifier = Modifier, onError: () -> Unit = {}) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(lifecycleOwner) {
        var disposed = false
        var provider: ProcessCameraProvider? = null
        var camera: Camera? = null
        val stateObserver = Observer<CameraState> { state ->
            AppUsageState.setCamera(state.type == CameraState.Type.OPEN)
        }
        val future = ProcessCameraProvider.getInstance(context)

        future.addListener({
            if (disposed) return@addListener
            try {
                val p = future.get()
                provider = p
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val selector = if (p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                    CameraSelector.DEFAULT_BACK_CAMERA
                } else {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                }
                p.unbindAll()
                camera = p.bindToLifecycle(lifecycleOwner, selector, preview).also {
                    it.cameraInfo.cameraState.observe(lifecycleOwner, stateObserver)
                }
            } catch (e: Exception) {
                AppUsageState.setCamera(false)
                onError()
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            disposed = true
            camera?.cameraInfo?.cameraState?.removeObserver(stateObserver)
            provider?.unbindAll()
            AppUsageState.setCamera(false)
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}
