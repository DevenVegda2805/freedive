package dev.freedive

internal val Item.detailText: String?
    get() = when (this) {
        Item(1, "Tide") -> "Tide · High water at noon"
        Item(2, "Reef") -> "Reef · Sheltered lagoon"
        else -> null
    }

internal fun Item.verifiesDetail(text: CharSequence, visible: Boolean): Boolean =
    visible && detailText == text.toString()
