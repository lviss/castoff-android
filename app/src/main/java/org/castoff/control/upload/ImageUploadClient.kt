package org.castoff.control.upload

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * One successfully uploaded image, as returned by the daemon's `/images`
 * endpoint: `url`/`container` are ready to drop straight into an ordinary
 * FCast `Play`, and `id` is what `SetImageWallpaper` references.
 */
@Serializable
data class UploadedImage(
    val id: String,
    val url: String,
    val container: String,
)

/**
 * One entry in `GET /images`'s listing, as returned by the daemon's
 * `upload.rs` (`ImageListItem`): every stored image's id, original upload
 * content type, and whether it's currently tagged for idle-screen wallpaper
 * rotation. The wallpapers screen's source for its thumbnail grid --
 * [ImageUploadClient.imageUrl] turns [id] into the `GET /images/<id>` URL
 * that fetches its bytes.
 */
@Serializable
data class StoredImageInfo(
    val id: String,
    val contentType: String,
    val wallpaper: Boolean,
)

/**
 * Client for the castoff daemon's image upload endpoint: a plain local HTTP
 * `POST /images`, deliberately separate from the FCast TCP control port
 * (`FCastClient`) since FCast's own frame cap is 32 KiB, nowhere near enough
 * for a phone photo -- see the daemon's `upload.rs` and README's "Image
 * uploads (private extension)". Defaults to port 46900, the daemon's
 * `CASTOFF_IMAGE_PORT`-overridable default, independent of the FCast control
 * port.
 */
class ImageUploadClient(private val host: String, private val port: Int = DEFAULT_PORT) {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun upload(bytes: ByteArray, contentType: String): Result<UploadedImage> =
        withContext(Dispatchers.IO) {
            runCatching {
                val connection = URL("http://$host:$port/images").openConnection() as HttpURLConnection
                try {
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    connection.connectTimeout = CONNECT_TIMEOUT_MS
                    connection.readTimeout = READ_TIMEOUT_MS
                    connection.setRequestProperty("Content-Type", contentType)
                    connection.setFixedLengthStreamingMode(bytes.size)
                    connection.outputStream.use { it.write(bytes) }

                    val status = connection.responseCode
                    if (status !in 200..299) {
                        val error = connection.errorStream?.readBytes()?.toString(Charsets.UTF_8)
                        throw IOException("upload failed ($status): ${error ?: "no response body"}")
                    }
                    val responseBody = connection.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
                    json.decodeFromString(UploadedImage.serializer(), responseBody)
                } finally {
                    connection.disconnect()
                }
            }
        }

    /** `GET /images`: every image the daemon has stored, for the wallpapers screen's thumbnail grid. */
    suspend fun list(): Result<List<StoredImageInfo>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val connection = URL("http://$host:$port/images").openConnection() as HttpURLConnection
                try {
                    connection.requestMethod = "GET"
                    connection.connectTimeout = CONNECT_TIMEOUT_MS
                    connection.readTimeout = READ_TIMEOUT_MS

                    val status = connection.responseCode
                    if (status !in 200..299) {
                        val error = connection.errorStream?.readBytes()?.toString(Charsets.UTF_8)
                        throw IOException("list failed ($status): ${error ?: "no response body"}")
                    }
                    val responseBody = connection.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
                    json.decodeFromString(ListSerializer(StoredImageInfo.serializer()), responseBody)
                } finally {
                    connection.disconnect()
                }
            }
        }

    /** `DELETE /images/<id>`: removes one stored image (404 surfaces as a failure if [id] is unknown). */
    suspend fun delete(id: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val connection = URL("http://$host:$port/images/$id").openConnection() as HttpURLConnection
                try {
                    connection.requestMethod = "DELETE"
                    connection.connectTimeout = CONNECT_TIMEOUT_MS
                    connection.readTimeout = READ_TIMEOUT_MS

                    val status = connection.responseCode
                    if (status !in 200..299) {
                        val error = connection.errorStream?.readBytes()?.toString(Charsets.UTF_8)
                        throw IOException("delete failed ($status): ${error ?: "no response body"}")
                    }
                } finally {
                    connection.disconnect()
                }
            }
        }

    /** `DELETE /images`: removes every stored image; always 204 even when there are none. */
    suspend fun deleteAll(): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val connection = URL("http://$host:$port/images").openConnection() as HttpURLConnection
                try {
                    connection.requestMethod = "DELETE"
                    connection.connectTimeout = CONNECT_TIMEOUT_MS
                    connection.readTimeout = READ_TIMEOUT_MS

                    val status = connection.responseCode
                    if (status !in 200..299) {
                        val error = connection.errorStream?.readBytes()?.toString(Charsets.UTF_8)
                        throw IOException("delete all failed ($status): ${error ?: "no response body"}")
                    }
                } finally {
                    connection.disconnect()
                }
            }
        }

    /** The `GET /images/<id>` URL this client's host/port serves [id]'s bytes from. */
    fun imageUrl(id: String): String = "http://$host:$port/images/$id"

    companion object {
        /** Matches the daemon's `upload::DEFAULT_UPLOAD_PORT`; the daemon overrides it via `CASTOFF_IMAGE_PORT`. */
        const val DEFAULT_PORT = 46900
        private const val CONNECT_TIMEOUT_MS = 5000
        private const val READ_TIMEOUT_MS = 15000

        /**
         * Resolves a `QueueItemMessage.thumbnail` value (`FCastClient`'s
         * `Messages.kt`) into a URL this app can load directly: already
         * absolute for a YouTube thumbnail (the daemon's `yt-dlp` lookup), or
         * a path like `/images/<id>` for an uploaded image's own thumbnail --
         * see `images.rs`'s `thumbnail_path_for_file_url` on the daemon side,
         * which deliberately returns that bare path rather than a full URL
         * since it doesn't know the image port's externally-visible host.
         * `null` for anything without a thumbnail at all.
         */
        fun resolveThumbnailUrl(host: String, thumbnail: String?): String? {
            if (thumbnail.isNullOrBlank()) return null
            return if (thumbnail.startsWith("http://") || thumbnail.startsWith("https://")) {
                thumbnail
            } else {
                "http://$host:$DEFAULT_PORT$thumbnail"
            }
        }
    }
}
