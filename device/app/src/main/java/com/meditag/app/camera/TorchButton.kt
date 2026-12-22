package com.meditag.app.camera

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meditag.domain.capture.TorchMode

/**
 * 取景画面上的补光灯大字开关：自动 → 手动开 → 手动关 循环切换。
 * 无闪光灯机型禁用并显示原因；深色胶囊保证在相机画面上可读。
 * 文案保持短句（不带「点击切换」后缀），避免在顶部悬浮栏里挤压其他控件。
 */
@Composable
internal fun TorchButton(
    mode: TorchMode,
    torchOn: Boolean,
    hasFlash: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = when {
        !hasFlash -> "无补光灯"
        mode == TorchMode.AUTO -> if (torchOn) "补光灯·自动开" else "补光灯·自动"
        mode == TorchMode.MANUAL_ON -> "补光灯·开"
        else -> "补光灯·关"
    }
    Row(
        modifier = modifier
            .height(48.dp)
            .background(
                if (hasFlash && torchOn) Color(0xFF1268D6) else Color.Black.copy(alpha = 0.62f),
                CircleShape,
            )
            .clickable(enabled = hasFlash, onClick = onToggle)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/** 自动 → 手动开 → 手动关 → 自动。 */
internal fun nextTorchMode(mode: TorchMode): TorchMode = when (mode) {
    TorchMode.AUTO -> TorchMode.MANUAL_ON
    TorchMode.MANUAL_ON -> TorchMode.MANUAL_OFF
    TorchMode.MANUAL_OFF -> TorchMode.AUTO
}
