package io.github.cmdjulian.tippkurve.kicktipp

/** A chat in the list of a group. [date] is empty as long as nobody has written anything. */
data class Chat(val id: String, val title: String, val date: String, val preview: String)

/** Later messages have higher ids. */
data class ChatMessage(val id: Long, val sender: String, val text: String, val isOwn: Boolean)
