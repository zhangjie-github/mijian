package com.mijian.keepass.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mijian.keepass.AppViewModel
import com.mijian.keepass.ui.components.IconCircleButton
import com.mijian.keepass.ui.components.MainBottomBar
import com.mijian.keepass.ui.components.MijianCard
import com.mijian.keepass.ui.theme.BrandGradientBlue
import com.mijian.keepass.ui.theme.backgroundBrush
import com.mijian.keepass.util.ClipboardHelper
import com.mijian.keepass.util.PasswordGenerator
import com.mijian.keepass.util.PasswordOptions
import kotlin.math.roundToInt

@Composable
fun GeneratorScreen(viewModel: AppViewModel) {
    val context = LocalContext.current
    var options by remember {
        mutableStateOf(PasswordOptions())
    }
    var refreshKey by remember { mutableStateOf(0) }
    val password = remember(options, refreshKey) {
        PasswordGenerator.generate(options)
    }
    val strengthLabel = PasswordGenerator.strengthLabel(options)
    val strengthProgress = PasswordGenerator.strengthProgress(options)
    val entropy = PasswordGenerator.entropyBits(options).roundToInt()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush())
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 20.dp, end = 20.dp, top = 14.dp, bottom = 20.dp
            )
        ) {
            item {
                Text(
                    text = "密码生成器",
                    style = MaterialTheme.typography.headlineLarge
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "使用系统安全随机数，生成足够强的密码",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(20.dp))
            }

            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(30.dp))
                        .background(Brush.linearGradient(BrandGradientBlue))
                ) {
                    Box(
                        modifier = Modifier
                            .size(150.dp)
                            .align(Alignment.TopEnd)
                            .background(Color.White.copy(alpha = 0.08f), CircleShape)
                    )
                    Column(modifier = Modifier.padding(22.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "生成的密码",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                            Spacer(Modifier.weight(1f))
                            IconCircleButton(
                                icon = Icons.Rounded.Refresh,
                                contentDescription = "重新生成",
                                onClick = { refreshKey++ },
                                tint = Color.White,
                                background = Color.White.copy(alpha = 0.16f),
                                size = 36.dp
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = password,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            ),
                            color = Color.White
                        )
                        Spacer(Modifier.height(18.dp))
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White)
                                .clickable {
                                    ClipboardHelper.copy(
                                        context = context,
                                        text = password,
                                        sensitive = true,
                                        label = "生成的密码",
                                        onCopied = viewModel::showMessage
                                    )
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.ContentCopy,
                                null,
                                tint = BrandGradientBlue.first(),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "复制密码",
                                style = MaterialTheme.typography.titleSmall,
                                color = BrandGradientBlue.first()
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            item {
                MijianCard(contentPadding = 0.dp) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "密码长度",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${options.length}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = options.length.toFloat(),
                            onValueChange = { options = options.copy(length = it.roundToInt()) },
                            valueRange = 8f..64f,
                            steps = 55,
                            modifier = Modifier.padding(horizontal = 18.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                            )
                        )
                        Spacer(Modifier.height(8.dp))
                        OptionRow(
                            title = "大写字母",
                            subtitle = "A-Z",
                            checked = options.uppercase,
                            onCheckedChange = { options = options.copy(uppercase = it) }
                        )
                        OptionDivider()
                        OptionRow(
                            title = "小写字母",
                            subtitle = "a-z",
                            checked = options.lowercase,
                            onCheckedChange = { options = options.copy(lowercase = it) }
                        )
                        OptionDivider()
                        OptionRow(
                            title = "数字",
                            subtitle = "0-9",
                            checked = options.digits,
                            onCheckedChange = { options = options.copy(digits = it) }
                        )
                        OptionDivider()
                        OptionRow(
                            title = "特殊符号",
                            subtitle = "!@#$%^&*",
                            checked = options.symbols,
                            onCheckedChange = { options = options.copy(symbols = it) }
                        )
                        OptionDivider()
                        OptionRow(
                            title = "排除易混淆字符",
                            subtitle = "0 O 1 l I |",
                            checked = options.avoidAmbiguous,
                            onCheckedChange = { options = options.copy(avoidAmbiguous = it) }
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            item {
                MijianCard(contentPadding = 18.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Security,
                            null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(text = "密码强度", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "$strengthLabel · $entropy 位熵",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(strengthProgress)
                                .height(8.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color(0xFF00C2A8), Color(0xFF4E8CFF))
                                    )
                                )
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "生成的密码不会上传或保存，离开页面即丢弃。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        MainBottomBar(selectedIndex = 1, onSelect = viewModel::selectTab)
    }
}

@Composable
private fun OptionRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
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
private fun OptionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 18.dp),
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    )
}
