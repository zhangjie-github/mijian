package com.mijian.keepass.vault.kdbx

import com.kunzisoft.keepass.database.element.Entry
import com.kunzisoft.keepass.database.element.Field
import com.mijian.keepass.core.vault.CustomFieldValidator

/**
 * 自定义字段的分类与保留名判断。
 * OTP、KP2A 等字段由专用逻辑维护，编辑表单中不展示也不能覆盖。
 */
object ExtraFields {

    fun isReserved(name: String): Boolean = CustomFieldValidator.isReserved(name)

    fun isStandard(name: String): Boolean = CustomFieldValidator.isStandard(name)

    fun editable(entry: Entry): List<Field> =
        entry.getExtraFields().filterNot { isReserved(it.name) }
}
