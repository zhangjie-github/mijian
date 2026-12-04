/*
 * Copyright 2019 Jeremy Jamet / Kunzisoft.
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
package com.kunzisoft.keepass.database.element

import com.kunzisoft.keepass.database.element.security.ProtectedString

class Field {

    var name: String = ""
    var protectedValue: ProtectedString = ProtectedString()

    constructor(name: String, value: ProtectedString = ProtectedString()) {
        this.name = name
        this.protectedValue = value
    }

    constructor(fieldToCopy: Field) {
        this.name = fieldToCopy.name
        this.protectedValue = fieldToCopy.protectedValue
    }

    fun clear() {
        protectedValue.clear()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Field) return false

        if (name != other.name) return false
        if (protectedValue != other.protectedValue) return false

        return true
    }

    override fun hashCode(): Int {
        var result = name.hashCode()
        result = 31 * result + protectedValue.hashCode()
        return result
    }

    companion object {

    }
}

/**
 * Remove the first field with the [name]
 */
fun MutableList<Field>.removeFirstWhen(name: String) {
    this.firstOrNull { it.name == name }?.let {
        this.remove(it)
    }
}

/**
 * Return true if contains field with the [name]
 */
fun List<Field>.containsWhen(name: String): Boolean {
    return this.firstOrNull { it.name == name } != null
}
