package com.mijian.keepass.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mijian.keepass.AppViewModel
import com.mijian.keepass.Screen
import com.mijian.keepass.ui.screens.AddEntryScreen
import com.mijian.keepass.ui.screens.EditEntryScreen
import com.mijian.keepass.ui.screens.EntryDetailScreen
import com.mijian.keepass.ui.screens.SettingsScreen
import com.mijian.keepass.ui.screens.UnlockScreen
import com.mijian.keepass.ui.screens.VaultScreen
import com.mijian.keepass.ui.screens.VaultSetupScreen
import com.mijian.keepass.ui.screens.WebDavOpenScreen
import kotlinx.coroutines.delay

@Composable
fun MijianApp(
    viewModel: AppViewModel,
    onOpenAutofillSettings: () -> Unit
) {
    BackHandler(enabled = viewModel.canHandleBack()) {
        viewModel.goBack()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = viewModel.screen,
            transitionSpec = {
                (fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 12 })
                    .togetherWith(fadeOut(tween(150)) + slideOutHorizontally(tween(200)) { -it / 20 })
            },
            label = "screen"
        ) { screen ->
            when (screen) {
                is Screen.Setup -> VaultSetupScreen(
                    viewModel = viewModel,
                    canCancel = screen.canCancel,
                    onBack = if (screen.canCancel) viewModel::goBack else null
                )
                is Screen.Unlock -> key(viewModel.lockEpoch, screen.record.id) {
                    UnlockScreen(
                        viewModel = viewModel,
                        record = screen.record,
                        autoTriggerBiometric = screen.autoTriggerBiometric,
                        biometricTriggerEpoch = viewModel.biometricTriggerEpoch,
                        onSwitchVault = { viewModel.openVaultSetup(canCancel = true) }
                    )
                }
                is Screen.Vault -> VaultScreen(viewModel)
                is Screen.EntryDetail -> EntryDetailScreen(viewModel, screen.entryId)
                is Screen.AddEntry -> AddEntryScreen(viewModel, screen.groupId)
                is Screen.EditEntry -> EditEntryScreen(viewModel, screen.entryId)
                is Screen.Settings -> SettingsScreen(
                    viewModel = viewModel,
                    onOpenAutofillSettings = onOpenAutofillSettings
                )
                is Screen.WebDavOpen -> WebDavOpenScreen(
                    viewModel = viewModel,
                    onBack = viewModel::goBack
                )
            }
        }

        val message = viewModel.message
        LaunchedEffect(message?.id) {
            if (message != null) {
                delay(2400)
                viewModel.consumeMessage(message.id)
            }
        }
        AnimatedVisibility(
            visible = message != null,
            enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 100.dp, start = 24.dp, end = 24.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.inverseSurface,
                shadowElevation = 10.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.inversePrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = message?.text.orEmpty(),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.inverseOnSurface
                    )
                }
            }
        }

        val incoming = viewModel.pendingIncomingImport
        if (incoming != null) {
            val currentName = viewModel.vault?.name
            AlertDialog(
                onDismissRequest = viewModel::dismissIncomingVaultImport,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.UploadFile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                title = { Text("导入外部密码库？") },
                text = {
                    Text(
                        if (currentName != null) {
                            "收到文件「${incoming.displayName}」。导入将替换当前密码库「$currentName」并清除原指纹解锁与同步配置，如尚未同步请先备份。"
                        } else {
                            "将「${incoming.displayName}」导入设为本机密码库。"
                        }
                    )
                },
                confirmButton = {
                    TextButton(onClick = viewModel::confirmIncomingVaultImport) {
                        Text(if (currentName != null) "替换并导入" else "导入")
                    }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::dismissIncomingVaultImport) {
                        Text("取消")
                    }
                }
            )
        }
    }
}
