package com.mijian.keepass.autofill

import android.app.assist.AssistStructure
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId

enum class AutofillFieldType {
    USERNAME,
    PASSWORD
}

data class AutofillField(
    val id: AutofillId,
    val type: AutofillFieldType
)

data class ParsedForm(
    val fields: List<AutofillField>,
    val packageName: String?,
    val webDomain: String?,
    val activityName: String?
)

object AutofillParser {

    private val usernameHints = setOf(
        View.AUTOFILL_HINT_USERNAME.lowercase(),
        View.AUTOFILL_HINT_EMAIL_ADDRESS.lowercase()
    )
    private val passwordHints = setOf(
        View.AUTOFILL_HINT_PASSWORD.lowercase()
    )

    fun parse(structure: AssistStructure): ParsedForm {
        val fields = mutableListOf<AutofillField>()
        var webDomain: String? = null

        for (windowIndex in 0 until structure.windowNodeCount) {
            val root = structure.getWindowNodeAt(windowIndex).rootViewNode
            traverse(root) { node ->
                if (webDomain.isNullOrBlank() && !node.webDomain.isNullOrBlank()) {
                    webDomain = node.webDomain
                }
                val autofillId = node.autofillId ?: return@traverse

                val hints = node.autofillHints
                    ?.map { it.lowercase() }
                    ?: emptyList()
                val idEntry = node.idEntry?.lowercase().orEmpty()
                val inputType = node.inputType

                val type = when {
                    hints.any { it in passwordHints } -> AutofillFieldType.PASSWORD
                    hints.any { it in usernameHints } -> AutofillFieldType.USERNAME
                    isPasswordInput(inputType) -> AutofillFieldType.PASSWORD
                    isUsernameInput(idEntry, inputType) -> AutofillFieldType.USERNAME
                    else -> null
                }

                if (type != null && fields.none { it.id == autofillId }) {
                    fields += AutofillField(autofillId, type)
                }
            }
        }

        val component = structure.activityComponent
        return ParsedForm(
            fields = fields,
            packageName = component?.packageName,
            webDomain = webDomain,
            activityName = component?.className
        )
    }

    private fun traverse(node: AssistStructure.ViewNode, action: (AssistStructure.ViewNode) -> Unit) {
        action(node)
        for (index in 0 until node.childCount) {
            traverse(node.getChildAt(index), action)
        }
    }

    private fun isPasswordInput(inputType: Int): Boolean {
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    private fun isUsernameInput(idEntry: String, inputType: Int): Boolean {
        if (isPasswordInput(inputType)) return false
        if ((inputType and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false
        return listOf("username", "user", "email", "account", "login", "phone", "mobile")
            .any { idEntry.contains(it) }
    }
}
