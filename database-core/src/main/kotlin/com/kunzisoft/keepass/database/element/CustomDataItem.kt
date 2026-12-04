package com.kunzisoft.keepass.database.element


class CustomDataItem {

    val key: String
    var value: String
    var lastModificationTime: DateInstant? = null

    constructor(key: String, value: String, lastModificationTime: DateInstant? = null) {
        this.key = key
        this.value = value
        this.lastModificationTime = lastModificationTime
    }

    override fun toString(): String {
        return value
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CustomDataItem) return false

        if (key != other.key) return false
        if (value != other.value) return false
        if (lastModificationTime != other.lastModificationTime) return false

        return true
    }

    override fun hashCode(): Int {
        var result = key.hashCode()
        result = 31 * result + value.hashCode()
        result = 31 * result + (lastModificationTime?.hashCode() ?: 0)
        return result
    }

    companion object {
    }
}