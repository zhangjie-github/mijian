package com.mijian.keepass.vault.kdbx

import com.kunzisoft.keepass.database.element.Field
import java.util.Locale

/**
 * 自定义字段的分类与保留名判断。
 * OTP、KP2A 等字段由专用逻辑维护，编辑表单中不展示也不能覆盖。
 */
object ExtraFields {

    private val standardNames = setOf("title", "username", "password", "url", "notes")

    fun isReserved(name: String): Boolean {
        val key = name.trim().lowercase(Locale.ROOT)
        return key.startsWith("otp") ||
            key.startsWith("totp") ||
            key.startsWith("hmacotp") ||
            key.startsWith("timeotp") ||
            key.startsWith("kp2a_url")
    }

    fun isStandard(name: String): Boolean =
        name.trim().lowercase(Locale.ROOT) in standardNames

    fun editable(entry: com.kunzisoft.keepass.database.element.Entry): List<Field> =
        entry.getExtraFields().filterNot { isReserved(it.name) }
}
