package com.mijian.keepass.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.mijian.keepass.AppViewModel
import com.mijian.keepass.Screen
import com.mijian.keepass.ui.components.MainBottomBar
import com.mijian.keepass.ui.screens.AddEntryScreen
import com.mijian.keepass.ui.screens.EditEntryScreen
import com.mijian.keepass.ui.screens.EntryDetailScreen
import com.mijian.keepass.ui.screens.GeneratorScreen
import com.mijian.keepass.ui.screens.HomeScreen
import com.mijian.keepass.ui.screens.SettingsScreen
import com.mijian.keepass.ui.screens.UnlockScreen
import com.mijian.keepass.ui.screens.VaultScreen
import com.mijian.keepass.ui.screens.WebDavOpenScreen
import kotlinx.coroutines.delay

@Composable
fun MijianApp(
    viewModel: AppViewModel,
    onOpenAutofillSettings: () -> Unit
) {
    BackHandler(enabled = viewModel.screen != Screen.Home) {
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
                is Screen.Home -> HomeScreen(
                    viewModel = viewModel,
                    onOpenAutofillSettings = onOpenAutofillSettings
                )
                is Screen.Unlock -> key(viewModel.lockEpoch) {
                    UnlockScreen(
                        viewModel = viewModel,
                        record = screen.record,
                        onBack = viewModel::goBack
                    )
                }
                is Screen.Vault -> VaultScreen(viewModel)
                is Screen.EntryDetail -> EntryDetailScreen(viewModel, screen.entry)
                is Screen.AddEntry -> AddEntryScreen(viewModel, screen.group)
                is Screen.EditEntry -> EditEntryScreen(viewModel, screen.entry)
                is Screen.Generator -> GeneratorScreen(viewModel)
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
    }
}
