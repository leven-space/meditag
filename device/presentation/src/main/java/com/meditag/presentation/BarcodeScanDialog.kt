package com.meditag.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meditag.domain.scan.BarcodeKind
import com.meditag.domain.scan.BarcodeResult
import com.meditag.presentation.components.HealthPillButton
import com.meditag.presentation.theme.ElderlyColors

/**
 * 拍照扫码面板：全屏相机取景 + 悬浮控件（不再用左右分栏，避免按钮挤压与遮挡取景框）。
 *
 * [viewfinder] 由 app 层注入实时相机扫码实现（只负责预览与补光灯按钮）；引导框、提示、
 * 读到码后的结果卡和操作按钮都由本面板悬浮在相机上。读到码后先展示码文本与类型，
 * 由用户点「开始识别」才发起 AI 归纳，避免误扫直接改表单。
 */
@Composable
fun BarcodeScanDialog(
    onDismiss: () -> Unit,
    onConfirm: (BarcodeResult) -> Unit,
    onManualInput: () -> Unit,
    viewfinder: @Composable (Modifier, (BarcodeResult) -> Unit, () -> Unit) -> Unit,
) {
    BackHandler(onBack = onDismiss)
    var scanned by remember { mutableStateOf<BarcodeResult?>(null) }
    var unavailable by remember { mutableStateOf<String?>(null) }
    var scanEpoch by remember { mutableIntStateOf(0) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF16181C)),
        ) {
            if (unavailable == null) {
                key(scanEpoch) {
                    viewfinder(
                        Modifier.fillMaxSize(),
                        { result -> scanned = result },
                        { unavailable = "相机不可用，可改用手动输入" },
                    )
                }
            } else {
                Text(
                    unavailable.orEmpty(),
                    color = Color.White,
                    fontSize = 26.sp,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            // 顶部悬浮栏：取消 + 标题；右侧留给取景器的补光灯按钮
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HealthPillButton(
                    text = "取消",
                    onClick = onDismiss,
                    containerColor = FloatingSurface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
                Surface(
                    shape = CircleShape,
                    color = FloatingSurface,
                    tonalElevation = 0.dp,
                    shadowElevation = 4.dp,
                ) {
                    Text(
                        text = "拍照扫码",
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }
            }

            // 取景框：只在未扫到码时显示，避开顶部栏与底部提示/按钮
            if (scanned == null) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val frameWidth = maxWidth * SCAN_FRAME_WIDTH_RATIO
                    val frameHeight = maxHeight * SCAN_FRAME_HEIGHT_RATIO
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(bottom = SCAN_FRAME_BOTTOM_INSET)
                            .size(width = frameWidth, height = frameHeight)
                            .border(4.dp, ScanFrameColor, RoundedCornerShape(20.dp)),
                    )
                }
            }

            // 底部悬浮区：提示/结果卡 + 一行操作按钮
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val result = scanned
                if (result != null) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = FloatingSurface,
                        tonalElevation = 0.dp,
                        shadowElevation = 4.dp,
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "读到：${result.text}",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = when (result.kind) {
                                    BarcodeKind.TRACE_CODE -> "药品追溯码 · 自动查说明书"
                                    BarcodeKind.PRODUCT_CODE -> "商品包装条码"
                                    BarcodeKind.OTHER -> "二维码 / 其它码"
                                },
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Medium,
                                color = ElderlyColors.OnPrimarySoft,
                                maxLines = 1,
                            )
                        }
                    }
                } else {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "把条形码、二维码或 20 位追溯码对准框",
                            color = Color.White,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.62f))
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (result != null) {
                        HealthPillButton(
                            text = "开始识别",
                            onClick = { onConfirm(result) },
                            modifier = Modifier.weight(1.2f),
                        )
                    }
                    HealthPillButton(
                        text = "重新扫",
                        onClick = {
                            scanned = null
                            unavailable = null
                            scanEpoch += 1
                        },
                        containerColor = FloatingSurface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    HealthPillButton(
                        text = "手动输入",
                        onClick = onManualInput,
                        containerColor = FloatingSurface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

private val FloatingSurface = Color.White.copy(alpha = 0.92f)
private val ScanFrameColor = Color(0xFF4F46E5)
private const val SCAN_FRAME_WIDTH_RATIO = 0.44f
private const val SCAN_FRAME_HEIGHT_RATIO = 0.34f
private val SCAN_FRAME_BOTTOM_INSET = 46.dp
