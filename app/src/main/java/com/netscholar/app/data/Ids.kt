package com.netscholar.app.data

import kotlin.random.Random

private const val CHARS = "abcdefghijklmnopqrstuvwxyz0123456789"

/**
 * Time-sortable document ID: newer documents get SMALLER ids, so Firestore's default order (by document id)
 * returns newest first. This lets us page feeds with a simple equality filter and no composite index.
 */
fun newSortableId(): String {
    val reversed = (9_999_999_999_999L - System.currentTimeMillis()).toString().padStart(13, '0')
    val tail = (1..6).map { CHARS[Random.nextInt(CHARS.length)] }.joinToString("")
    return "${reversed}_$tail"
}
