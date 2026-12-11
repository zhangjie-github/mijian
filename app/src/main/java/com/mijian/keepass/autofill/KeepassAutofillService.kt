package com.mijian.keepass.autofill

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.widget.RemoteViews
import com.mijian.keepass.platform.android.AndroidVaultSession

class KeepassAutofillService : AutofillService() {

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback
    ) {
        try {
            val structure = request.fillContexts.lastOrNull()?.structure
            if (structure == null) {
                callback.onSuccess(null)
                return
            }
            val form = AutofillParser.parse(structure)
            if (form.fields.isEmpty()) {
                callback.onSuccess(null)
                return
            }

            val response = FillResponse.Builder()
            val snapshot = AndroidVaultSession.snapshotOrNullBlocking()

            if (snapshot != null) {
                val matched = AutofillMatcher.findMatches(snapshot, form.packageName, form.webDomain)
                val candidates = if (matched.isNotEmpty()) matched else snapshot.entries
                if (candidates.isEmpty()) {
                    callback.onSuccess(null)
                    return
                }
                var added = 0
                candidates
                    .sortedByDescending { entry ->
                        if (form.webDomain != null &&
                            entry.url.contains(form.webDomain, ignoreCase = true)
                        ) 1 else 0
                    }
                    .take(8)
                    .forEach { entry ->
                        val password = AndroidVaultSession.readPasswordBlocking(entry.id)
                        try {
                            AutofillDatasetFactory.build(this, entry, password, form.fields)?.let {
                                response.addDataset(it)
                                added++
                            }
                        } finally {
                            password?.fill('\u0000')
                        }
                    }
                if (added == 0) {
                    callback.onSuccess(null)
                    return
                }
            } else {
                val ids = form.fields.map { it.id }.toTypedArray()
                val intent = Intent(this, AutofillPickerActivity::class.java).apply {
                    val bundle = android.os.Bundle().apply {
                        putParcelable(AutofillPickerActivity.EXTRA_STRUCTURE, structure)
                        putParcelableArray(AutofillPickerActivity.EXTRA_IDS, ids)
                        putStringArray(
                            AutofillPickerActivity.EXTRA_TYPES,
                            form.fields.map { it.type.name }.toTypedArray()
                        )
                        putString(AutofillPickerActivity.EXTRA_PACKAGE, form.packageName)
                        putString(AutofillPickerActivity.EXTRA_DOMAIN, form.webDomain)
                    }
                    putExtra(AutofillPickerActivity.EXTRA_BUNDLE, bundle)
                }
                val flags = PendingIntent.FLAG_CANCEL_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                val pendingIntent = PendingIntent.getActivity(
                    this,
                    (System.currentTimeMillis() and 0xFFFF).toInt(),
                    intent,
                    flags
                )
                val presentation: RemoteViews = AutofillDatasetFactory.presentation(
                    this,
                    "解锁密鉴",
                    "点击选择账号并填充"
                )
                val authDataset = Dataset.Builder(presentation).apply {
                    form.fields.forEach { field ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            setField(field.id, null)
                        } else {
                            @Suppress("DEPRECATION")
                            setValue(field.id, null)
                        }
                    }
                    setAuthentication(pendingIntent.intentSender)
                }.build()
                response.addDataset(authDataset)
            }

            callback.onSuccess(response.build())
        } catch (error: Exception) {
            callback.onFailure(error.message ?: "自动填充失败")
        }
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        callback.onSuccess()
    }
}
