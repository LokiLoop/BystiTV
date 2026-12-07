package tv.boosty.app

import android.content.Context
import android.content.Intent
import android.widget.Toast
import tv.boosty.settings.SettingsRepository
import org.json.JSONArray

/**
 * Shared handoff from any list screen to the preview/player stack.
 * Keeps intent extras and the history schema in one place.
 */
object VideoLaunch {
    fun play(
        context: Context,
        video: BoostyApiClient.Video,
        resumePosition: Long,
        queue: List<BoostyApiClient.Video>
    ) {
        val ordered = VideoStreamSelector.ordered(video)
        val variants = ordered.ifEmpty { video.streamVariants }
        val qualityVariants = VideoStreamSelector.all(video).ifEmpty { video.streamVariants }
        val url = variants.firstOrNull()?.url ?: video.streamUrl
        if (url.isNullOrBlank()) {
            Toast.makeText(
                context,
                "Видео недоступно: Boosty не предоставил адрес воспроизведения",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        saveHistory(context, video)
        PersonalLibraryRepository.get(context).saveQueue(queue, video.id, resumePosition)
        val playerIntent = Intent(context, NativePlayerActivity::class.java)
            .putExtra(NativePlayerActivity.EXTRA_STREAM_URL, url)
            .putStringArrayListExtra(
                NativePlayerActivity.EXTRA_FALLBACK_URLS,
                ArrayList(
                    (if (variants.isNotEmpty()) variants.map { it.url } else video.streamCandidates)
                        .filter { it.startsWith("https://") && it != url }
                )
            )
            .putStringArrayListExtra(
                NativePlayerActivity.EXTRA_QUALITY_URLS,
                ArrayList(qualityVariants.map { it.url })
            )
            .putStringArrayListExtra(
                NativePlayerActivity.EXTRA_QUALITY_LABELS,
                ArrayList(qualityVariants.map { it.label })
            )
            .putExtra(NativePlayerActivity.EXTRA_MEDIA_ID, video.id)
            .putExtra(NativePlayerActivity.EXTRA_VIDEO_ID, video.videoId)
            .putExtra(NativePlayerActivity.EXTRA_MEDIA_TITLE, video.displayTitle())
            .putExtra(NativePlayerActivity.EXTRA_START_POSITION, resumePosition)
            .putExtra(NativePlayerActivity.EXTRA_REFERER, "https://boosty.to/${video.blogUrl}/")
            .putStringArrayListExtra(
                NativePlayerActivity.EXTRA_PLAYLIST_IDS,
                ArrayList(queue.filter { (VideoStreamSelector.preferredUrl(it) ?: it.streamUrl)?.startsWith("https://") == true }.map { it.id })
            )
            .putStringArrayListExtra(
                NativePlayerActivity.EXTRA_PLAYLIST_URLS,
                ArrayList(queue.mapNotNull { (VideoStreamSelector.preferredUrl(it) ?: it.streamUrl)?.takeIf { value -> value.startsWith("https://") } })
            )
        context.startActivity(
            VideoPreviewActivity.createIntent(
                context,
                playerIntent,
                video.blogUrl,
                video.postId,
                video.creator,
                video.description,
                video.preview
            )
        )
    }

    /** Reconstruct the currently previewed video from the preview Activity intent. */
    fun videoFromIntent(intent: Intent): BoostyApiClient.Video? {
        val blog = intent.getStringExtra(VideoPreviewActivity.EXTRA_BLOG).orEmpty()
        val postId = intent.getStringExtra(VideoPreviewActivity.EXTRA_POST_ID).orEmpty()
        val mediaId = intent.getStringExtra(NativePlayerActivity.EXTRA_MEDIA_ID).orEmpty()
            .ifBlank { listOf(blog, postId).filter(String::isNotBlank).joinToString(":") }
        if (mediaId.isBlank()) return null
        val stream = intent.getStringExtra(NativePlayerActivity.EXTRA_STREAM_URL)
        val qualityUrls = intent.getStringArrayListExtra(NativePlayerActivity.EXTRA_QUALITY_URLS).orEmpty()
        val qualityLabels = intent.getStringArrayListExtra(NativePlayerActivity.EXTRA_QUALITY_LABELS).orEmpty()
        val variants = qualityLabels.zip(qualityUrls).mapNotNull { (label, url) ->
            if (url.startsWith("https://")) BoostyApiClient.StreamVariant(label.ifBlank { "Качество" }, url) else null
        }
        val candidates = intent.getStringArrayListExtra(NativePlayerActivity.EXTRA_FALLBACK_URLS)
            .orEmpty()
            .filter { it.startsWith("https://") } + listOfNotNull(stream?.takeIf { it.startsWith("https://") })
        return BoostyApiClient.Video(
            id = mediaId,
            postId = postId,
            blogUrl = blog,
            creator = intent.getStringExtra(VideoPreviewActivity.EXTRA_CREATOR).orEmpty(),
            title = intent.getStringExtra(NativePlayerActivity.EXTRA_MEDIA_TITLE).orEmpty().ifBlank { "Видео" },
            description = intent.getStringExtra(VideoPreviewActivity.EXTRA_DESCRIPTION).orEmpty(),
            preview = intent.getStringExtra(VideoPreviewActivity.EXTRA_PREVIEW),
            streamUrl = stream,
            date = 0L,
            duration = null,
            access = null,
            streamCandidates = candidates.distinct(),
            streamVariants = variants,
            videoId = intent.getStringExtra(NativePlayerActivity.EXTRA_VIDEO_ID)
        )
    }

    fun saveHistory(context: Context, video: BoostyApiClient.Video) {
        if (!SettingsRepository(context).recordHistory()) return
        HistoryStore.append(context, video)
    }
}
