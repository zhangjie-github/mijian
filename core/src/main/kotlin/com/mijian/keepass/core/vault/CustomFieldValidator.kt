package com.mijian.keepass.core.vault

import java.util.Locale

/**
 * Shared validation rules for KeePass custom entry fields.
 *
 * Reserved fields (OTP / KP2A) and standard KeePass fields must not be
 * overwritten by user-defined custom fields.
 */
object CustomFieldValidator {

    private val standardNames = setOf("title", "username", "password", "url", "notes")

    fun isReserved(name: String): Boolean {
        val key = name.trim().lowercase(Locale.ROOT)
        return key.startsWith("otp") ||
            key.startsWith("totp") ||
            key.startsWith("hmacotp") ||
            key.startsWith("timeotp") ||
            key.startsWith("kp2a_url") ||
            key.startsWith("kpex_passkey_")
    }

    fun isStandard(name: String): Boolean =
        name.trim().lowercase(Locale.ROOT) in standardNames

    fun validate(fields: List<FieldDraft>): String? {
        if (fields.any { it.name.isBlank() && it.value.isNotEmpty() }) {
            return "请填写自定义字段名称"
        }
        if (fields.any {
                it.name.isNotBlank() && (isReserved(it.name) || isStandard(it.name))
            }
        ) {
            return "自定义字段名称不可用"
        }
        val names = fields.filter { it.name.isNotBlank() }
            .map { it.name.trim().lowercase(Locale.ROOT) }
        if (names.size != names.distinct().size) {
            return "自定义字段名称不能重复"
        }
        return null
    }
}
