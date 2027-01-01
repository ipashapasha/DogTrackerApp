package com.example.dogtracker.data.backup

import android.content.ContentResolver
import android.database.SQLException
import androidx.core.net.toUri
import com.example.dogtracker.data.PhotoStore
import com.example.dogtracker.data.backup.BackupCodec.toDto
import com.example.dogtracker.data.backup.BackupCodec.toEntity
import com.example.dogtracker.data.db.BackupDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.IOException
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.Base64

/** What the Dog tab needs for "Сохранить копию в файл" and restore; faked in tests. */
interface Backups {
    /** Writes the backup to a document the user picked (a content URI string). */
    suspend fun export(uri: String)

    /** Replaces all data with the backup in the picked document. Throws [BackupFormatException] or [IOException]. */
    suspend fun import(uri: String)
}

/**
 * One JSON file through the Storage Access Framework: the user picks where it goes (the phone,
 * or Google Drive via the system picker), the app itself never touches the network.
 */
class BackupRepository(
    private val resolver: ContentResolver,
    private val backupDao: BackupDao,
    private val photoStore: PhotoStore,
    private val now: () -> Instant,
) : Backups {

    override suspend fun export(uri: String) = withContext(Dispatchers.IO) {
        val text = BackupCodec.encode(snapshot())
        val stream = resolver.openOutputStream(uri.toUri(), "wt") ?: throw IOException("No output stream for $uri")
        stream.bufferedWriter().use { it.write(text) }
    }

    override suspend fun import(uri: String) = withContext(Dispatchers.IO) {
        val stream = try {
            resolver.openInputStream(uri.toUri())
        } catch (e: FileNotFoundException) {
            throw IOException(e)
        } ?: throw IOException("No input stream for $uri")
        val text = stream.bufferedReader().use { it.readText() }
        restore(BackupCodec.decode(text))
    }

    suspend fun snapshot(): BackupFile {
        val dogs = backupDao.dogs()
        val photo = dogs.firstOrNull()?.photoUri
            ?.let { photoStore.file(it) }
            ?.takeIf { it.exists() }
            ?.let { Base64.getEncoder().encodeToString(it.readBytes()) }
        return BackupFile(
            exportedAt = now().toEpochMilli(),
            dogs = dogs.map { it.toDto() },
            procedureTypes = backupDao.procedureTypes().map { it.toDto() },
            events = backupDao.events().map { it.toDto() },
            plans = backupDao.plans().map { it.toDto() },
            photoJpeg = photo,
        )
    }

    suspend fun restore(file: BackupFile) {
        if (file.dogs.isEmpty()) throw BackupFormatException(newerVersion = false)
        val oldPhotos = backupDao.dogs().mapNotNull { it.photoUri }
        val photo = file.photoJpeg?.let { encoded ->
            val bytes = try {
                Base64.getDecoder().decode(encoded)
            } catch (e: IllegalArgumentException) {
                throw BackupFormatException(newerVersion = false, cause = e)
            }
            photoStore.saveBytes(bytes)
        }
        try {
            val dogs = file.dogs.mapIndexed { i, dog -> dog.toEntity(photo.takeIf { i == 0 }) }
            backupDao.replaceAll(
                dogs,
                file.procedureTypes.map { it.toEntity() },
                file.events.map { it.toEntity() },
                file.plans.map { it.toEntity() },
            )
        } catch (e: IllegalArgumentException) {
            // A bad enum name or date in the file.
            photo?.let { photoStore.delete(it) }
            throw BackupFormatException(newerVersion = false, cause = e)
        } catch (e: DateTimeParseException) {
            photo?.let { photoStore.delete(it) }
            throw BackupFormatException(newerVersion = false, cause = e)
        } catch (e: SQLException) {
            // Broken references between records; the transaction left the old data as it was.
            photo?.let { photoStore.delete(it) }
            throw BackupFormatException(newerVersion = false, cause = e)
        }
        oldPhotos.forEach { photoStore.delete(it) }
    }
}
