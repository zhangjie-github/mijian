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
package com.kunzisoft.keepass.database.element.group

import com.kunzisoft.keepass.database.element.CustomData
import com.kunzisoft.keepass.database.element.DateInstant
import com.kunzisoft.keepass.database.element.Tags
import com.kunzisoft.keepass.database.element.database.DatabaseVersioned
import com.kunzisoft.keepass.database.element.entry.EntryKDBX
import com.kunzisoft.keepass.database.element.node.NodeId
import com.kunzisoft.keepass.database.element.node.NodeIdUUID
import com.kunzisoft.keepass.database.element.node.NodeKDBXInterface
import com.kunzisoft.keepass.database.element.node.NodeType
import java.util.UUID

class GroupKDBX : GroupVersioned<UUID, UUID, GroupKDBX, EntryKDBX>, NodeKDBXInterface {

    override var usageCount: ULong = 0u
    override var locationChanged = DateInstant()
    override var customData = CustomData()
    var notes = ""
    var isExpanded = true
    var enableSearching: Boolean? = null
    var enableAutoType: Boolean? = null
    var defaultAutoTypeSequence: String = ""
    var lastTopVisibleEntry: UUID = DatabaseVersioned.UUID_ZERO
    override var tags = Tags()
    override var previousParentGroup: UUID = DatabaseVersioned.UUID_ZERO

    override var expires: Boolean = false

    override val type: NodeType
        get() = NodeType.GROUP

    override fun initNodeId(): NodeId<UUID> {
        return NodeIdUUID()
    }

    override fun copyNodeId(nodeId: NodeId<UUID>): NodeId<UUID> {
        return NodeIdUUID(nodeId.id)
    }

    constructor() : super()

    @Synchronized
    fun updateWith(
        source: GroupKDBX,
        updateParents: Boolean = true
    ) {
        super.updateWith(source, updateParents)
        usageCount = source.usageCount
        locationChanged = DateInstant(source.locationChanged)
        // Add all custom elements in map
        customData = CustomData(source.customData)
        notes = source.notes
        isExpanded = source.isExpanded
        enableSearching = source.enableSearching
        enableAutoType = source.enableAutoType
        defaultAutoTypeSequence = source.defaultAutoTypeSequence
        lastTopVisibleEntry = source.lastTopVisibleEntry
        tags = source.tags
        previousParentGroup = source.previousParentGroup
    }

    override fun afterAssignNewParent() {
        locationChanged = DateInstant()
    }

    companion object {

    }
}
