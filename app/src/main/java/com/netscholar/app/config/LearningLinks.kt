package com.netscholar.app.config

/**
 * Google learning tools that open in the user's own Google account (their app if installed, otherwise the browser).
 * Edit the list here. NotebookLM may be renamed by Google, so check the link now and then.
 */
object LearningLinks {
    data class Link(val title: String, val description: String, val url: String)

    val ALL = listOf(
        Link("Google Classroom", "See your classes, assignments and deadlines.", "https://classroom.google.com"),
        Link("NotebookLM", "Turn your notes and PDFs into summaries, quizzes and audio overviews.", "https://notebooklm.google.com"),
        Link("Google Drive", "Your files, including everything you share in NetScholar.", "https://drive.google.com"),
        Link("Google Docs", "Write and share your assignments and notes.", "https://docs.google.com"),
        Link("Google Meet", "Hold a video study session with your group.", "https://meet.google.com"),
        Link("Google Scholar", "Find research papers and citations.", "https://scholar.google.com")
    )

    const val GEMINI_KEY_PAGE = "https://aistudio.google.com/apikey"
}
