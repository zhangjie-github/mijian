/*
 * Copyright 2021 Jeremy Jamet / Kunzisoft.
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
 */
package com.kunzisoft.keepass.database.element.template


data class TemplateAttribute(
    var label: String,
    var type: TemplateAttributeType,
    var protected: Boolean = false,
    var options: TemplateAttributeOption = TemplateAttributeOption(),
    var action: TemplateAttributeAction = TemplateAttributeAction.NONE
) {

    var alias: String?
        get() {
            return options.alias
        }
        set(value) {
            options.alias = value
        }

    var default: String
        get() {
            return this.options.default
        }
        set(value) {
            this.options.default = value
        }

    companion object {
    }
}