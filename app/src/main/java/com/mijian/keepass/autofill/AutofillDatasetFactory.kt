package com.mijian.keepass.autofill

import android.content.Context
import android.service.autofill.Dataset
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import com.mijian.keepass.R
import com.mijian.keepass.core.vault.EntryItem

object AutofillDatasetFactory {

    fun build(
        context: Context,
        entry: EntryItem,
        password: CharArray?,
        fields: List<AutofillField>
    ): Dataset? {
        val presentation = presentation(
            context,
            entry.title.ifBlank { "密鉴" },
            entry.username.ifBlank { entry.url }
        )
        val builder = Dataset.Builder(presentation)
        var hasValue = false

        fields.forEach { field ->
            when (field.type) {
                AutofillFieldType.USERNAME -> {
                    if (entry.username.isNotEmpty()) {
                        builder.setValue(field.id, AutofillValue.forText(entry.username))
                        hasValue = true
                    }
                }
                AutofillFieldType.PASSWORD -> {
                    if (password != null && password.isNotEmpty()) {
                        builder.setValue(field.id, AutofillValue.forText(String(password)))
                        hasValue = true
                    }
                }
            }
        }

        return if (hasValue) builder.build() else null
    }

    fun presentation(context: Context, title: String, subtitle: String): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.autofill_dataset)
        views.setTextViewText(R.id.autofill_title, title)
        views.setTextViewText(R.id.autofill_subtitle, subtitle)
        return views
    }
}
