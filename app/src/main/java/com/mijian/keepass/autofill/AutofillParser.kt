package com.mijian.keepass.autofill

import android.app.assist.AssistStructure
import android.os.Build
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

data class ParsedSaveForm(
    val username: String,
    val password: String,
    val packageName: String?,
    val webDomain: String?
)

/**
 * 兼容传统 Android View、Jetpack Compose（无 XML idEntry）与浏览器/WebView（htmlInfo）的自动填充表单解析器。
 */
object AutofillParser {

    private val usernameHints = setOf(
        View.AUTOFILL_HINT_USERNAME.lowercase(),
        View.AUTOFILL_HINT_EMAIL_ADDRESS.lowercase(),
        View.AUTOFILL_HINT_PHONE.lowercase(),
        "newusername",
        "phonenumber",
        "email"
    )
    private val passwordHints = setOf(
        View.AUTOFILL_HINT_PASSWORD.lowercase(),
        "newpassword",
        "current-password",
        "new-password"
    )

    private val usernameKeywords = listOf(
        "username", "user_name", "userid", "user_id", "user",
        "email", "e-mail", "mail", "account", "login", "phone", "mobile", "tel",
        "用户名", "账号", "帐号", "邮箱", "手机", "登录名"
    )

    private val passwordKeywords = listOf(
        "password", "passwd", "passcode", "pwd", "密码", "口令"
    )

    private val ignoredKeywords = listOf(
        "search", "query", "captcha", "otp", "totp", "sms", "verification", "verify",
        "搜索", "验证码", "校验码", "动态码"
    )

    private data class CandidateNode(
        val id: AutofillId,
        val explicitType: AutofillFieldType?,
        val editableText: Boolean,
        val currentText: String
    )

    fun parse(structure: AssistStructure): ParsedForm {
        val candidates = mutableListOf<CandidateNode>()
        var webDomain: String? = null

        for (windowIndex in 0 until structure.windowNodeCount) {
            val root = structure.getWindowNodeAt(windowIndex).rootViewNode
            traverse(root) { node ->
                if (webDomain.isNullOrBlank() && !node.webDomain.isNullOrBlank()) {
                    webDomain = node.webDomain
                }
                val autofillId = node.autofillId ?: return@traverse
                val classified = classifyNode(node)
                val editable = isLikelyEditableInput(node)
                if (classified != null || editable) {
                    if (candidates.none { it.id == autofillId }) {
                        candidates += CandidateNode(
                            id = autofillId,
                            explicitType = classified,
                            editableText = editable,
                            currentText = extractNodeText(node)
                        )
                    }
                }
            }
        }

        val fields = mutableListOf<AutofillField>()
        candidates.forEach { candidate ->
            candidate.explicitType?.let { fields += AutofillField(candidate.id, it) }
        }

        // Compose / 简易表单兜底：若已识别到密码框但没有显式用户名框，取其紧邻前一个可编辑文本框作为账号框
        val hasPassword = fields.any { it.type == AutofillFieldType.PASSWORD }
        val hasUsername = fields.any { it.type == AutofillFieldType.USERNAME }
        if (hasPassword && !hasUsername) {
            val firstPasswordIdx = candidates.indexOfFirst { it.explicitType == AutofillFieldType.PASSWORD }
            val fallbackUser = (firstPasswordIdx - 1 downTo 0)
                .map { candidates[it] }
                .firstOrNull { it.explicitType == null && it.editableText }
            if (fallbackUser != null) {
                fields.add(0, AutofillField(fallbackUser.id, AutofillFieldType.USERNAME))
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

    fun parseForSave(structure: AssistStructure): ParsedSaveForm {
        val parsed = parse(structure)
        val textById = HashMap<AutofillId, String>()
        for (windowIndex in 0 until structure.windowNodeCount) {
            val root = structure.getWindowNodeAt(windowIndex).rootViewNode
            traverse(root) { node ->
                val id = node.autofillId ?: return@traverse
                val value = extractNodeText(node)
                if (value.isNotEmpty()) {
                    textById[id] = value
                }
            }
        }
        val username = parsed.fields
            .firstOrNull { it.type == AutofillFieldType.USERNAME }
            ?.let { textById[it.id].orEmpty() }
            .orEmpty()
            .trim()
        val password = parsed.fields
            .firstOrNull { it.type == AutofillFieldType.PASSWORD }
            ?.let { textById[it.id].orEmpty() }
            .orEmpty()
        return ParsedSaveForm(
            username = username,
            password = password,
            packageName = parsed.packageName,
            webDomain = parsed.webDomain
        )
    }

    private fun classifyNode(node: AssistStructure.ViewNode): AutofillFieldType? {
        val hints = node.autofillHints?.map { it.lowercase() }.orEmpty()
        if (hints.any { it in passwordHints }) return AutofillFieldType.PASSWORD
        if (hints.any { it in usernameHints }) return AutofillFieldType.USERNAME

        val htmlInfo = node.htmlInfo
        if (htmlInfo != null && htmlInfo.tag.equals("input", ignoreCase = true)) {
            val attrs = htmlInfo.attributes.orEmpty().associate {
                it.first.lowercase() to it.second.lowercase()
            }
            val htmlType = attrs["type"].orEmpty()
            val autocomplete = attrs["autocomplete"].orEmpty()
            if (htmlType == "hidden" || htmlType == "submit" || htmlType == "button" ||
                htmlType == "checkbox" || htmlType == "radio" || htmlType == "search"
            ) {
                return null
            }
            if (htmlType == "password" || autocomplete.contains("password")) {
                return AutofillFieldType.PASSWORD
            }
            if (htmlType == "email" || autocomplete.contains("username") || autocomplete.contains("email")) {
                return AutofillFieldType.USERNAME
            }
            val htmlName = listOf(attrs["name"], attrs["id"], attrs["placeholder"])
                .filterNotNull()
                .joinToString(" ")
            if (ignoredKeywords.any { htmlName.contains(it) }) return null
            if (passwordKeywords.any { htmlName.contains(it) }) return AutofillFieldType.PASSWORD
            if (usernameKeywords.any { htmlName.contains(it) }) return AutofillFieldType.USERNAME
        }

        val inputType = node.inputType
        if (isPasswordInput(inputType)) return AutofillFieldType.PASSWORD
        if (isEmailInput(inputType)) return AutofillFieldType.USERNAME

        if (!isLikelyEditableInput(node)) return null

        val descriptors = buildList {
            node.idEntry?.let { add(it.lowercase()) }
            node.hint?.let { add(it.lowercase()) }
            node.contentDescription?.toString()?.let { add(it.lowercase()) }
        }.joinToString(" ")

        if (descriptors.isNotEmpty()) {
            if (ignoredKeywords.any { descriptors.contains(it) }) return null
            if (passwordKeywords.any { descriptors.contains(it) }) return AutofillFieldType.PASSWORD
            if (usernameKeywords.any { descriptors.contains(it) }) return AutofillFieldType.USERNAME
        }

        return null
    }

    private fun isLikelyEditableInput(node: AssistStructure.ViewNode): Boolean {
        val inputClass = node.inputType and InputType.TYPE_MASK_CLASS
        if (inputClass == InputType.TYPE_CLASS_TEXT || inputClass == InputType.TYPE_CLASS_PHONE) {
            return true
        }
        val className = node.className.orEmpty()
        if (className.contains("EditText", ignoreCase = true) ||
            className.contains("TextInput", ignoreCase = true)
        ) {
            return true
        }
        if (node.htmlInfo?.tag.equals("input", ignoreCase = true)) {
            val type = node.htmlInfo?.attributes
                ?.firstOrNull { it.first.equals("type", ignoreCase = true) }
                ?.second
                ?.lowercase()
                ?: "text"
            return type in setOf("text", "email", "tel", "password", "")
        }
        return node.autofillType == View.AUTOFILL_TYPE_TEXT && node.isFocusable
    }

    private fun extractNodeText(node: AssistStructure.ViewNode): String {
        val fromAutofill = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            node.autofillValue?.takeIf { it.isText }?.textValue?.toString()
        } else {
            null
        }
        return fromAutofill?.takeIf { it.isNotEmpty() }
            ?: node.text?.toString().orEmpty()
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

    private fun isEmailInput(inputType: Int): Boolean {
        if ((inputType and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
    }
}
