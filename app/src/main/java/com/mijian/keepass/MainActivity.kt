package com.mijian.keepass

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import com.mijian.keepass.platform.android.applyScreenSecurity
import com.mijian.keepass.ui.MijianApp
import com.mijian.keepass.ui.theme.MijianTheme

class MainActivity : FragmentActivity() {

    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyScreenSecurity(viewModel.blockScreenshots)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            dispatchIncomingIntent(intent)
        }
        setContent {
            LaunchedEffect(viewModel.blockScreenshots) {
                applyScreenSecurity(viewModel.blockScreenshots)
            }
            MijianTheme {
                MijianApp(
                    viewModel = viewModel,
                    onOpenAutofillSettings = { openAutofillSettings() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        dispatchIncomingIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        viewModel.refreshAfterExternalChange()
    }

    private fun dispatchIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(
                intent,
                Intent.EXTRA_STREAM,
                Uri::class.java
            )
            else -> null
        }
        if (uri != null) {
            viewModel.handleIncomingVaultUri(uri)
        }
    }

    private fun openAutofillSettings() {
        val packageUri = Uri.parse("package:$packageName")
        val request = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, packageUri)
        val opened = runCatching { startActivity(request) }.isSuccess
        if (!opened) {
            runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
    }
}
