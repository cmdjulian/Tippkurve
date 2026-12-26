package io.github.cmdjulian.tippkurve.kicktipp

/** A chat in the list of a group. [date] is empty as long as nobody has written anything. */
data class Chat(val id: String, val title: String, val date: String, val preview: String)

/** Later messages have higher ids. [time] looks like the kick-off of a match, such as "30.08.26 14:21". */
data class ChatMessage(val id: Long, val sender: String, val text: String, val isOwn: Boolean, val time: String = "")

/** Where Kicktipp itself writes down what the admin has changed. */
internal val Chat.isLog: Boolean get() = title == "Logbuch"
