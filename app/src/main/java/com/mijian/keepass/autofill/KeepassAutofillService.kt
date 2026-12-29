package com.mijian.keepass.autofill

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveInfo
import android.service.autofill.SaveRequest
import android.widget.inline.InlinePresentationSpec
import com.mijian.keepass.core.vault.DomainMatcher
import com.mijian.keepass.platform.android.AndroidVaultSession
import com.mijian.keepass.platform.android.DatabaseStore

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

            val inlineSpecs: List<InlinePresentationSpec> =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    request.inlineSuggestionsRequest?.inlinePresentationSpecs.orEmpty()
                } else {
                    emptyList()
                }
            val maxInlineCount: Int =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    request.inlineSuggestionsRequest?.maxSuggestionCount ?: 0
                } else {
                    0
                }

            val response = FillResponse.Builder()
            val snapshot = AndroidVaultSession.snapshotOrNullBlocking()

            if (snapshot != null) {
                val matched = AutofillMatcher.findMatches(snapshot, form.packageName, form.webDomain)
                val candidates = if (matched.isNotEmpty()) matched else snapshot.entries
                var added = 0
                candidates
                    .sortedByDescending { entry ->
                        if (DomainMatcher.matchesWebDomain(entry.url, form.webDomain)) 2
                        else if (form.packageName != null && entry.url.contains(form.packageName, ignoreCase = true)) 1
                        else 0
                    }
                    .take(8)
                    .forEach { entry ->
                        val spec = if (added < maxInlineCount && inlineSpecs.isNotEmpty()) {
                            inlineSpecs[minOf(added, inlineSpecs.lastIndex)]
                        } else {
                            null
                        }
                        val password = AndroidVaultSession.readPasswordBlocking(entry.id)
                        try {
                            AutofillDatasetFactory.build(this, entry, password, form.fields, spec)?.let {
                                response.addDataset(it)
                                added++
                            }
                        } finally {
                            password?.fill('\u0000')
                        }
                    }
                attachSaveInfoIfApplicable(response, form)
                if (added == 0 && form.fields.none { it.type == AutofillFieldType.PASSWORD }) {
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
                val spec = if (maxInlineCount > 0) inlineSpecs.firstOrNull() else null
                response.addDataset(
                    AutofillDatasetFactory.buildAuthDataset(this, form.fields, pendingIntent, spec)
                )
                attachSaveInfoIfApplicable(response, form)
            }

            callback.onSuccess(response.build())
        } catch (error: Exception) {
            callback.onFailure(error.message ?: "自动填充失败")
        }
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        try {
            if (!DatabaseStore(this).hasVault()) {
                callback.onSuccess()
                return
            }
            val structure = request.fillContexts.lastOrNull()?.structure
            if (structure == null) {
                callback.onSuccess()
                return
            }
            val saveForm = AutofillParser.parseForSave(structure)
            if (saveForm.password.isEmpty()) {
                callback.onSuccess()
                return
            }
            val intent = Intent(this, AutofillSaveActivity::class.java).apply {
                putExtra(AutofillSaveActivity.EXTRA_USERNAME, saveForm.username)
                putExtra(AutofillSaveActivity.EXTRA_PASSWORD, saveForm.password)
                putExtra(AutofillSaveActivity.EXTRA_PACKAGE, saveForm.packageName)
                putExtra(AutofillSaveActivity.EXTRA_DOMAIN, saveForm.webDomain)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val pendingIntent = PendingIntent.getActivity(
                    this,
                    (System.currentTimeMillis() and 0xFFFF).toInt(),
                    intent,
                    PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
                )
                callback.onSuccess(pendingIntent.intentSender)
            } else {
                startActivity(intent)
                callback.onSuccess()
            }
        } catch (error: Exception) {
            callback.onFailure(error.message ?: "保存密码失败")
        }
    }

    private fun attachSaveInfoIfApplicable(response: FillResponse.Builder, form: ParsedForm) {
        if (!DatabaseStore(this).hasVault()) return
        val passwordIds = form.fields
            .filter { it.type == AutofillFieldType.PASSWORD }
            .map { it.id }
            .toTypedArray()
        if (passwordIds.isEmpty()) return

        val usernameIds = form.fields
            .filter { it.type == AutofillFieldType.USERNAME }
            .map { it.id }
            .toTypedArray()

        val saveType = if (usernameIds.isNotEmpty()) {
            SaveInfo.SAVE_DATA_TYPE_PASSWORD or SaveInfo.SAVE_DATA_TYPE_USERNAME
        } else {
            SaveInfo.SAVE_DATA_TYPE_PASSWORD
        }
        val builder = SaveInfo.Builder(saveType, passwordIds)
        if (usernameIds.isNotEmpty()) {
            builder.setOptionalIds(usernameIds)
        }
        response.setSaveInfo(builder.build())
    }
}
