package com.mijian.keepass.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mijian.keepass.core.security.PasswordGenerator
import kotlin.math.roundToInt

/**
 * 可配置的密码生成面板，复用 `:core` 的 [PasswordGenerator]。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PasswordGeneratorSheet(
    onDismissRequest: () -> Unit,
    onUsePassword: (String) -> Unit
) {
    var options by remember { mutableStateOf(PasswordGenerator.Options()) }
    var refreshKey by remember { mutableIntStateOf(0) }
    val safeOptions = if (
        !options.useUpper && !options.useLower && !options.useDigits && !options.useSymbols
    ) {
        options.copy(useLower = true)
    } else {
        options
    }
    val password = remember(safeOptions, refreshKey) { PasswordGenerator.generate(safeOptions) }
    val strengthLabel = PasswordGenerator.strengthLabel(safeOptions)
    val strengthProgress = PasswordGenerator.strengthProgress(safeOptions)
    val entropy = PasswordGenerator.entropyBits(safeOptions).roundToInt()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun updateOptions(candidate: PasswordGenerator.Options) {
        if (candidate.useUpper || candidate.useLower || candidate.useDigits || candidate.useSymbols) {
            options = candidate
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "生成密码",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                IconCircleButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "关闭",
                    onClick = onDismissRequest,
                    size = 34.dp
                )
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                        RoundedCornerShape(18.dp)
                    )
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = password,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.4.sp
                    ),
                    modifier = Modifier.weight(1f)
                )
                IconCircleButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "重新生成",
                    onClick = { refreshKey++ },
                    tint = MaterialTheme.colorScheme.primary,
                    background = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                    size = 34.dp
                )
            }

            Spacer(Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "$strengthLabel · $entropy 位熵",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.tertiary
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "${safeOptions.length} 位",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(strengthProgress)
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFF00C2A8), Color(0xFF4E8CFF))
                            )
                        )
                )
            }

            Spacer(Modifier.height(18.dp))

            MijianCard(contentPadding = 0.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "密码长度",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${safeOptions.length}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = safeOptions.length.toFloat(),
                    onValueChange = { options = safeOptions.copy(length = it.roundToInt()) },
                    valueRange = 8f..64f,
                    steps = 55,
                    modifier = Modifier.padding(horizontal = 18.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                    )
                )
                Spacer(Modifier.height(6.dp))
                PasswordOptionRow(
                    title = "大写字母",
                    subtitle = "A-Z",
                    checked = safeOptions.useUpper,
                    onCheckedChange = { updateOptions(safeOptions.copy(useUpper = it)) }
                )
                PasswordOptionDivider()
                PasswordOptionRow(
                    title = "小写字母",
                    subtitle = "a-z",
                    checked = safeOptions.useLower,
                    onCheckedChange = { updateOptions(safeOptions.copy(useLower = it)) }
                )
                PasswordOptionDivider()
                PasswordOptionRow(
                    title = "数字",
                    subtitle = "0-9",
                    checked = safeOptions.useDigits,
                    onCheckedChange = { updateOptions(safeOptions.copy(useDigits = it)) }
                )
                PasswordOptionDivider()
                PasswordOptionRow(
                    title = "特殊符号",
                    subtitle = "!@#\$%^&*",
                    checked = safeOptions.useSymbols,
                    onCheckedChange = { updateOptions(safeOptions.copy(useSymbols = it)) }
                )
                PasswordOptionDivider()
                PasswordOptionRow(
                    title = "排除易混淆字符",
                    subtitle = "I l 1 O 0 o",
                    checked = safeOptions.avoidAmbiguous,
                    onCheckedChange = { options = safeOptions.copy(avoidAmbiguous = it) }
                )
            }

            Spacer(Modifier.height(18.dp))

            GradientButton(
                text = "使用此密码",
                onClick = { onUsePassword(password) }
            )

            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun PasswordOptionRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = MaterialTheme.colorScheme.primary
            )
        )
    }
}

@Composable
private fun PasswordOptionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 18.dp),
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    )
}
