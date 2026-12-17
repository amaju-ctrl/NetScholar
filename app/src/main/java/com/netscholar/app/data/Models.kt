package com.netscholar.app.data

import com.google.firebase.Timestamp

data class Post(
    val id: String,
    val postType: String,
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
    val imageDriveFileId: String?,
    val imageUrl: String?,
    val pollOptions: List<String>?,
    val pollPoints: Int,
    val bg: Int,
    val code: String?,
    val codeLang: String?,
    val department: String,
    val faculty: String,
    val locked: Boolean,
    val ratingCount: Long,
    val averageRating: Double,
    val commentCount: Long,
    val createdAt: Timestamp?
)

data class NewPost(
    val postType: String = "MATERIAL",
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
    val mimeType: String? = null,
    val imageDriveFileId: String? = null,
    val imageUrl: String? = null,
    val imageMimeType: String? = null,
    val pollOptions: List<String>? = null,
    val pollCorrect: Int = 0,
    val pollPoints: Int = 1,
    val pollExplanation: String = "",
    val bg: Int = 0,
    val code: String? = null,
    val codeLang: String? = null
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
    val institutionId: String,
    val visibility: String = "public",
    val photoUrl: String? = null,
    val photoDriveFileId: String? = null
)

data class GroupMessage(
    val id: String,
    val senderId: String,
    val senderName: String,
    val senderUsername: String,
    val senderPhotoUrl: String?,
    val text: String,
    val audioUrl: String? = null,
    val audioDriveFileId: String? = null,
    val audioDurationSec: Int = 0,
    val createdAtMs: Long? = null
)

data class PublicProfile(
    val userId: String,
    val username: String,
    val fullName: String,
    val photoUrl: String?,
    val country: String,
    val institutionName: String,
    val institutionId: String,
    val faculty: String,
    val department: String,
    val yearOfAdmission: String,
    val level: String,
    val studentVerified: Boolean,
    val contributorGranted: Boolean,
    val totalUploads: Long,
    val interests: List<String>,
    val followersCount: Long,
    val followingCount: Long,
    val ambassador: Boolean = false,
    val association: String? = null,
    val institutionType: String = "University",
    val courseRep: String? = null,
    val repDepartment: String? = null,
    val achievements: List<String> = emptyList()
)

data class Comment(
    val id: String,
    val authorId: String,
    val authorName: String,
    val authorUsername: String,
    val authorPhotoUrl: String?,
    val authorVerified: Boolean,
    val text: String,
    val imageUrl: String?,
    val imageDriveFileId: String?
)

data class JoinRequest(
    val userId: String,
    val username: String,
    val fullName: String,
    val photoUrl: String?,
    val status: String
)
