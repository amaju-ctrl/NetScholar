package com.netscholar.app.data

import com.google.firebase.Timestamp

data class Post(
    val id: String,
    val authorId: String,
    val authorName: String,
    val authorUsername: String,
    val authorPhotoUrl: String?,
    val authorVerified: Boolean,
    val authorContributor: Boolean,
    val institutionId: String,
    val title: String,
    val courseName: String,
    val description: String,
    val level: String,
    val category: String,
    val fileFormat: String,
    val fileUrl: String,
    val fileName: String?,
    val driveFileId: String?,
    val ratingCount: Long,
    val averageRating: Double,
    val commentCount: Long,
    val createdAt: Timestamp?
)

data class NewPost(
    val title: String,
    val courseName: String,
    val description: String,
    val level: String,
    val category: String,
    val fileFormat: String,
    val fileUrl: String,
    val fileName: String? = null,
    val driveFileId: String? = null,
    val webViewLink: String? = null,
    val webContentLink: String? = null,
    val mimeType: String? = null
)

data class SavedItem(
    val id: String,
    val title: String,
    val courseName: String,
    val fileFormat: String,
    val fileUrl: String
)

data class StudyGroup(
    val id: String,
    val name: String,
    val description: String,
    val faculty: String,
    val department: String,
    val level: String,
    val creatorId: String,
    val creatorUsername: String,
    val memberCount: Long,
    val institutionId: String
)

data class GroupMessage(
    val id: String,
    val senderId: String,
    val senderName: String,
    val senderUsername: String,
    val senderPhotoUrl: String?,
    val text: String
)
