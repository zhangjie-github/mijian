package com.mijian.keepass

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.fragment.app.FragmentActivity
import com.mijian.keepass.ui.MijianApp
import com.mijian.keepass.ui.theme.MijianTheme

class MainActivity : FragmentActivity() {

    private val viewModel: AppViewModel by viewModels()
    private var backgroundAt: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MijianTheme {
                MijianApp(
                    viewModel = viewModel,
                    onOpenAutofillSettings = { openAutofillSettings() }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (backgroundAt > 0 && System.currentTimeMillis() - backgroundAt > AUTO_LOCK_MS) {
            viewModel.lockSilently()
        }
        backgroundAt = 0L
        viewModel.refreshAfterExternalChange()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            backgroundAt = System.currentTimeMillis()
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

    private companion object {
        const val AUTO_LOCK_MS = 5 * 60 * 1000L
    }
}
