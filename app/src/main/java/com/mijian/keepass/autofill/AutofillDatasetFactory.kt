package com.mijian.keepass.autofill

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.autofill.Dataset
import android.service.autofill.Field
import android.service.autofill.InlinePresentation
import android.service.autofill.Presentations
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import android.widget.inline.InlinePresentationSpec
import androidx.annotation.RequiresApi
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.v1.InlineSuggestionUi
import com.mijian.keepass.MainActivity
import com.mijian.keepass.R
import com.mijian.keepass.core.vault.EntryItem

object AutofillDatasetFactory {

    fun build(
        context: Context,
        entry: EntryItem,
        password: CharArray?,
        fields: List<AutofillField>,
        inlineSpec: InlinePresentationSpec? = null
    ): Dataset? {
        val title = entry.title.ifBlank { "密鉴" }
        val subtitle = entry.username.ifBlank { entry.url }
        val menuPresentation = presentation(context, title, subtitle)
        val inlinePresentation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && inlineSpec != null) {
            buildInlinePresentation(context, inlineSpec, title, subtitle)
        } else {
            null
        }

        var hasValue = false
        val datasetBuilder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val presentations = Presentations.Builder()
                .setMenuPresentation(menuPresentation)
                .apply {
                    if (inlinePresentation != null) setInlinePresentation(inlinePresentation)
                }
                .build()
            Dataset.Builder(presentations)
        } else {
            @Suppress("DEPRECATION")
            Dataset.Builder(menuPresentation)
        }

        fields.forEach { field ->
            val value: AutofillValue? = when (field.type) {
                AutofillFieldType.USERNAME ->
                    entry.username.takeIf { it.isNotEmpty() }?.let { AutofillValue.forText(it) }
                AutofillFieldType.PASSWORD ->
                    password?.takeIf { it.isNotEmpty() }?.let { AutofillValue.forText(String(it)) }
            }
            if (value != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    datasetBuilder.setField(field.id, Field.Builder().setValue(value).build())
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && inlinePresentation != null) {
                    @Suppress("DEPRECATION")
                    datasetBuilder.setValue(field.id, value, menuPresentation, inlinePresentation)
                } else {
                    @Suppress("DEPRECATION")
                    datasetBuilder.setValue(field.id, value)
                }
                hasValue = true
            }
        }

        return if (hasValue) datasetBuilder.build() else null
    }

    fun buildAuthDataset(
        context: Context,
        fields: List<AutofillField>,
        pendingIntent: PendingIntent,
        inlineSpec: InlinePresentationSpec? = null
    ): Dataset {
        val title = "解锁密鉴"
        val subtitle = "点击选择账号并填充"
        val menuPresentation = presentation(context, title, subtitle)
        val inlinePresentation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && inlineSpec != null) {
            buildInlinePresentation(context, inlineSpec, title, subtitle)
        } else {
            null
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val presentations = Presentations.Builder()
                .setMenuPresentation(menuPresentation)
                .apply {
                    if (inlinePresentation != null) setInlinePresentation(inlinePresentation)
                }
                .build()
            Dataset.Builder(presentations)
        } else {
            @Suppress("DEPRECATION")
            Dataset.Builder(menuPresentation)
        }

        fields.forEach { field ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                builder.setField(field.id, null)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && inlinePresentation != null) {
                @Suppress("DEPRECATION")
                builder.setValue(field.id, null, menuPresentation, inlinePresentation)
            } else {
                @Suppress("DEPRECATION")
                builder.setValue(field.id, null)
            }
        }
        builder.setAuthentication(pendingIntent.intentSender)
        return builder.build()
    }

    @SuppressLint("RestrictedApi")
    @RequiresApi(Build.VERSION_CODES.R)
    private fun buildInlinePresentation(
        context: Context,
        spec: InlinePresentationSpec,
        title: String,
        subtitle: String
    ): InlinePresentation? {
        return runCatching {
            val versions = UiVersions.getVersions(spec.style)
            if (!versions.contains(UiVersions.INLINE_UI_VERSION_1)) return null
            val attribution = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val contentBuilder = InlineSuggestionUi.newContentBuilder(attribution)
                .setTitle(title)
                .setContentDescription(if (subtitle.isNotBlank()) "$title · $subtitle" else title)
                .setStartIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
            if (subtitle.isNotBlank()) {
                contentBuilder.setSubtitle(subtitle)
            }
            InlinePresentation(contentBuilder.build().slice, spec, false)
        }.getOrNull()
    }

    fun presentation(context: Context, title: String, subtitle: String): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.autofill_dataset)
        views.setTextViewText(R.id.autofill_title, title)
        views.setTextViewText(R.id.autofill_subtitle, subtitle)
        return views
    }
}
