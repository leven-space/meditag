package com.meditag.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meditag.presentation.components.ElderlyScreen
import com.meditag.presentation.components.HealthBanner
import com.meditag.presentation.components.HealthBrandMark
import com.meditag.presentation.components.HealthCard
import com.meditag.presentation.components.HealthCodeField
import com.meditag.presentation.components.HealthPillButton
import com.meditag.presentation.theme.ElderlyColors

/**
 * 首次配对页（iPhone 健康引导页结构，横屏两栏）：
 * 左栏品牌徽标 + 两步彩色序号说明；右栏白卡只放「6 位数字大输入槽 + 一个主按钮」。
 * 老人不需要注册登录，配对成功后直接进入首页。
 */
@Composable
fun PairingScreen(
    viewModel: PairingViewModel,
    deviceModel: String,
    onPaired: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // 每次重新进入配对页（例如令牌被吊销）都从空白开始，避免旧的成功状态直接跳转。
    LaunchedEffect(Unit) {
        viewModel.reset()
    }

    LaunchedEffect(state.paired) {
        if (state.paired) onPaired()
    }

    ElderlyScreen {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1.05f),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    HealthBrandMark()
                    Column {
                        Text(
                            text = "安心药盒",
                            fontSize = 40.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 46.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "碰一碰，就知道能不能吃",
                            fontSize = 24.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                PairStep(
                    number = "1",
                    text = "请家人打开网页，进入「设备管理」点「添加设备」",
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White,
                )
                PairStep(
                    number = "2",
                    text = "把网页上的 6 位数字告诉您",
                    containerColor = ElderlyColors.Rose,
                    contentColor = Color.White,
                )
                Text(
                    text = "绑定后这台手机就能直接查药、录药，不用再登录",
                    fontSize = 24.sp,
                    lineHeight = 32.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HealthCard(
                modifier = Modifier.weight(0.95f),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "输入 6 位数字",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "数字在家人打开的网页上",
                        fontSize = 24.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HealthCodeField(
                    value = state.code,
                    onValueChange = viewModel::onCodeChange,
                    placeholder = "6 位数字",
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                )
                state.error?.let {
                    HealthBanner(
                        text = it,
                        containerColor = ElderlyColors.ExpiredSoft,
                        contentColor = ElderlyColors.OnExpiredSoft,
                        icon = Icons.Filled.Warning,
                    )
                }
                HealthPillButton(
                    text = if (state.pairing) "正在绑定…" else "开始使用",
                    onClick = { viewModel.pair(deviceModel) },
                    enabled = state.code.length == 6 && !state.pairing,
                    modifier = Modifier.fillMaxWidth(),
                )
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(
                        onClick = viewModel::openServerSettings,
                        modifier = Modifier.height(64.dp),
                    ) {
                        Text(
                            text = "服务器设置",
                            fontSize = 24.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (state.serverSaved) {
                    HealthBanner(
                        text = "地址已保存",
                        containerColor = ElderlyColors.ValidSoft,
                        contentColor = ElderlyColors.OnValidSoft,
                        icon = Icons.Filled.CheckCircle,
                    )
                }
            }
        }
    }
}

@Composable
private fun PairStep(
    number: String,
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(containerColor),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = contentColor,
            )
        }
        Text(
            text = text,
            modifier = Modifier.weight(1f).padding(top = 4.dp),
            fontSize = 24.sp,
            lineHeight = 32.sp,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
