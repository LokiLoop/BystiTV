package tv.boosty.app

internal fun BoostyApiClient.Video.displayTitle(): String {
    title.trim().takeIf { it.isNotEmpty() }?.let { return it }
    description.lineSequence()
        .map { it.trim() }
        .firstOrNull { it.isNotEmpty() && !it.startsWith("http", ignoreCase = true) }
        ?.take(90)
        ?.let { return it }
    return creator.trim().takeIf { it.isNotEmpty() }?.let { "Видео от $it" } ?: "Видео"
}
