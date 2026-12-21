package com.meditag.app.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.meditag.domain.capture.TorchMode

/** 相机权限状态：首次进入自动请求，拒绝后可通过 [request] 再次触发系统弹窗。 */
internal class CameraPermission(
    val granted: Boolean,
    val denied: Boolean,
    val request: () -> Unit,
)

@Composable
internal fun rememberCameraPermission(onDenied: () -> Unit): CameraPermission {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var denied by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { allowed ->
        granted = allowed
        denied = !allowed
        if (!allowed) onDenied()
    }
    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(Manifest.permission.CAMERA)
    }
    return CameraPermission(granted, denied) { launcher.launch(Manifest.permission.CAMERA) }
}

/** 相机权限未授予时的占位提示（两个取景器共用样式）。 */
@Composable
internal fun CameraPermissionPlaceholder(modifier: Modifier, text: String) {
    Box(modifier.background(Color(0xFF16181C)), contentAlignment = Alignment.Center) {
        Text(text = text, color = Color.White, fontSize = 24.sp, textAlign = TextAlign.Center)
    }
}

/** 预览视图：COMPATIBLE（TextureView）保证外层圆角裁剪生效。 */
internal fun createPreviewView(context: Context): PreviewView = PreviewView(context).apply {
    scaleType = PreviewView.ScaleType.FILL_CENTER
    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
}

/** 预览与帧分析统一 4:3（与引导框 ROI 映射一致）。 */
internal fun cameraAspectSelector(): ResolutionSelector =
    ResolutionSelector.Builder()
        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
        .build()

/** 帧分析降到 640×480 附近，降低 CPU/内存占用。 */
internal fun cameraAnalysisSelector(): ResolutionSelector =
    ResolutionSelector.Builder()
        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
        .setResolutionStrategy(
            ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
        )
        .build()

/** 补光灯状态持有者：把 CameraTorch 回调转成 Compose 可观察状态。 */
@Stable
internal class TorchController {
    var mode by mutableStateOf(TorchMode.AUTO)
        private set
    var on by mutableStateOf(false)
        private set
    var hasFlash by mutableStateOf(false)
        private set

    val torch = CameraTorch { newMode, newOn, flash ->
        mode = newMode
        on = newOn
        hasFlash = flash
    }
}

@Composable
internal fun rememberTorchController(): TorchController = remember { TorchController() }

/** 右上角补光灯按钮：与 64dp 顶部悬浮栏垂直居中对齐。 */
@Composable
internal fun BoxScope.CameraTorchButton(controller: TorchController) {
    TorchButton(
        mode = controller.mode,
        torchOn = controller.on,
        hasFlash = controller.hasFlash,
        onToggle = { controller.torch.setMode(nextTorchMode(controller.mode)) },
        modifier = Modifier.align(Alignment.TopEnd).padding(top = 18.dp, end = 10.dp),
    )
}
