package dev.bside.lizhi

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ConnectionResult
import androidx.media3.session.MediaSession.ControllerInfo
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.ListeningExecutorService

/** Browse the same local snapshot as the phone, without refreshing any source. */
@OptIn(UnstableApi::class)
internal class CarLibrary(
    private val context: Context,
    private val io: ListeningExecutorService
) : MediaLibrarySession.Callback {
    private val library by lazy { Library(context) }
    private val root = folder("root", context.getString(R.string.app_name), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
    private val sections = listOf(
        folder("albums", "唱片", MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS),
        folder("liked", "喜欢", MediaMetadata.MEDIA_TYPE_PLAYLIST)
    )

    override fun onConnect(session: MediaSession, controller: ControllerInfo): ConnectionResult {
        val result = ConnectionResult.AcceptedResultBuilder(session)
        if (controller.uid == context.applicationInfo.uid) return result.build()
        val car = session.isAutoCompanionController(controller) || session.isAutomotiveController(controller)
        val legacy = controller.controllerVersion == ControllerInfo.LEGACY_CONTROLLER_VERSION &&
            controller.packageName == ControllerInfo.LEGACY_CONTROLLER_PACKAGE_NAME && controller.uid < 0
        if (!controller.isTrusted && !car && !legacy) return ConnectionResult.reject()
        // A legacy transport can select an existing ID but cannot edit our playlist.
        val commands = ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
            .remove(Player.COMMAND_CHANGE_MEDIA_ITEMS)
        if (legacy) result.setAvailableSessionCommands(ConnectionResult.DEFAULT_SESSION_COMMANDS)
        return result.setAvailablePlayerCommands(commands.build()).build()
    }

    override fun onGetLibraryRoot(session: MediaLibrarySession, browser: ControllerInfo, params: LibraryParams?) =
        Futures.immediateFuture(LibraryResult.ofItem(root, params))

    override fun onGetItem(session: MediaLibrarySession, browser: ControllerInfo, mediaId: String) =
        io.submit<LibraryResult<MediaItem>> {
            val item = when {
                mediaId == root.mediaId -> root
                mediaId.startsWith(ALBUM) -> albums(tracks()).find { it.mediaId == mediaId }
                else -> sections.find { it.mediaId == mediaId } ?: resolve(mediaId)?.second?.browseItem(mediaId)
            }
            if (item == null) LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            else LibraryResult.ofItem(item, null)
        }

    override fun onGetChildren(session: MediaLibrarySession, browser: ControllerInfo, parentId: String,
                               page: Int, pageSize: Int, params: LibraryParams?) =
        io.submit<LibraryResult<ImmutableList<MediaItem>>> {
            if (page < 0 || pageSize <= 0) return@submit LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            val items = when {
                parentId == root.mediaId -> sections
                parentId == "albums" -> albums(tracks())
                parentId == "liked" -> liked(tracks()).map { it.browseItem(LIKED + it.id) }
                parentId.startsWith(ALBUM) -> tracks()
                    .filter { it.album == parentId.removePrefix(ALBUM) }.map { it.browseItem(it.id) }
                else -> return@submit LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            }
            val from = (page.toLong() * pageSize).coerceAtMost(items.size.toLong()).toInt()
            LibraryResult.ofItemList(items.drop(from).take(pageSize), params)
        }

    override fun onSetMediaItems(session: MediaSession, controller: ControllerInfo, mediaItems: List<MediaItem>,
                                 startIndex: Int, startPositionMs: Long): ListenableFuture<MediaItemsWithStartPosition> {
        if (controller.uid == context.applicationInfo.uid) {
            return super.onSetMediaItems(session, controller, mediaItems, startIndex, startPositionMs)
        }
        // Never play an external request's URI, extras or configuration. Expand its ID from our catalog.
        return io.submit<MediaItemsWithStartPosition> {
            val request = requireNotNull(mediaItems.singleOrNull())
            val query = request.requestMetadata.searchQuery
            val selection = if (request.mediaId.isEmpty() && query != null) search(query)
                else resolve(request.mediaId)
            val (queue, song) = requireNotNull(selection) { "Unknown media item" }
            MediaItemsWithStartPosition(queue.map { it.mediaItem() }, queue.indexOf(song), startPositionMs)
        }
    }

    private fun tracks() = library.cached().tracks.filterNot { it.uri.isNullOrBlank() }

    private fun search(query: String): Pair<List<Track>, Track>? {
        val term = query.trim().removePrefix("李志").trim()
        val list = tracks()
        val matches = list.filter { it.title.equals(term, ignoreCase = true) }
            .ifEmpty { list.filter { it.title.contains(term, true) || it.album.contains(term, true) } }
        return matches.firstOrNull()?.let { matches to it }
    }

    private fun liked(tracks: List<Track>): List<Track> {
        val ids = context.getSharedPreferences("user", Context.MODE_PRIVATE).getStringSet("liked", null).orEmpty()
        return tracks.filter { it.id in ids }
    }

    private fun resolve(id: String): Pair<List<Track>, Track>? {
        val fromLikes = id.startsWith(LIKED)
        val list = if (fromLikes) liked(tracks()) else tracks()
        val trackId = id.removePrefix(LIKED)
        val song = list.find { it.id == trackId } ?: return null
        val queue = if (fromLikes) list else list.filter { it.album == song.album }
        return queue to song
    }

    // Only metadata and stable IDs need to leave the app during browsing.
    private fun Track.browseItem(key: String) = MediaItem.Builder()
        .setMediaId(key).setMediaMetadata(mediaItem().mediaMetadata).build()

    private fun albums(tracks: List<Track>) = tracks.distinctBy { it.album }.map {
        folder(ALBUM + it.album, it.album, MediaMetadata.MEDIA_TYPE_ALBUM)
    }

    private fun folder(id: String, title: String, type: Int) = MediaItem.Builder()
        .setMediaId(id).setMediaMetadata(MediaMetadata.Builder()
            .setTitle(title).setMediaType(type).setIsBrowsable(true).setIsPlayable(false)
            .apply { if (type == MediaMetadata.MEDIA_TYPE_ALBUM) setArtworkUri(Covers.uri(title)) }
            .build()).build()

    private companion object {
        const val ALBUM = "album:"
        const val LIKED = "liked:"
    }
}
