/*
 * Copyright 2018 Jeremy Jamet / Kunzisoft.
 *
 * This file is part of KeePassDX.
 *
 *  KeePassDX is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  KeePassDX is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with KeePassDX.  If not, see <http://www.gnu.org/licenses/>.
 *
 */
package com.kunzisoft.keepass.database.element.entry


class AutoType {

    var enabled = true
    var obfuscationOptions = OBF_OPT_NONE
    var defaultSequence = ""
    private var windowSeqPairs = mutableListOf<AutoTypeItem>()

    constructor()

    constructor(autoType: AutoType) {
        this.enabled = autoType.enabled
        this.obfuscationOptions = autoType.obfuscationOptions
        this.defaultSequence = autoType.defaultSequence
        this.windowSeqPairs.clear()
        this.windowSeqPairs.addAll(autoType.windowSeqPairs)
    }

    fun add(key: String, value: String) {
        windowSeqPairs.add(AutoTypeItem(key, value))
    }

    fun doForEachAutoTypeItem(action: (key: String, value: String) -> Unit) {
        windowSeqPairs.forEach {
            action.invoke(it.key, it.value)
        }
    }

    private data class AutoTypeItem(var key: String, var value: String)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as AutoType

        if (enabled != other.enabled) return false
        if (obfuscationOptions != other.obfuscationOptions) return false
        if (defaultSequence != other.defaultSequence) return false
        if (windowSeqPairs != other.windowSeqPairs) return false

        return true
    }

    override fun hashCode(): Int {
        var result = enabled.hashCode()
        result = 31 * result + obfuscationOptions.hashCode()
        result = 31 * result + defaultSequence.hashCode()
        result = 31 * result + windowSeqPairs.hashCode()
        return result
    }

    companion object {
        private val OBF_OPT_NONE: UInt = 0u
    }
}
