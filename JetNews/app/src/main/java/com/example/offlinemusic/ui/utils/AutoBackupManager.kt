package com.example.offlinemusic.ui

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

private const val AUTO_BACKUP_PREFS = "auto_backup_prefs"
private const val KEY_MEDIASTORE_URI = "mediastore_uri"
private const val KEY_SAF_TREE_URI = "saf_tree_uri"

const val AUTO_BACKUP_FILENAME = "beats-auto-backup.json"
const val MANUAL_BACKUP_FILENAME = "beats-backup.json"
private const val BACKUP_SUBDIR = "Beats"

data class BackupLookupResult(val json: String, val label: String)

/**
 * Persists and discovers Beats JSON backups in user-accessible storage while
 * overwriting the existing auto-backup file in-place instead of creating copies.
 */
class AutoBackupManager(private val context: Context) {
    private val prefs = context.getSharedPreferences(AUTO_BACKUP_PREFS, Context.MODE_PRIVATE)
    private val resolver = context.contentResolver

    fun savedTreeUri(): Uri? =
        prefs.getString(KEY_SAF_TREE_URI, null)?.takeIf { it.isNotBlank() }?.let(Uri::parse)

    fun hasCustomFolder(): Boolean = savedTreeUri() != null

    fun folderDisplayText(): String {
        val tree = savedTreeUri() ?: return "Downloads/$BACKUP_SUBDIR/$AUTO_BACKUP_FILENAME"
        val docId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull().orEmpty()
        val tail = docId.substringAfter(':', docId).ifBlank { "Selected folder" }
        return "$tail/$AUTO_BACKUP_FILENAME"
    }

    fun setBackupFolder(treeUri: Uri): Boolean {
        val ok = runCatching {
            resolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            prefs.edit().putString(KEY_SAF_TREE_URI, treeUri.toString()).apply()
        }.isSuccess
        return ok
    }

    fun writeAutoBackup(json: String): Boolean {
        val bytes = json.toByteArray(Charsets.UTF_8)
        savedTreeUri()?.let { tree ->
            if (writeToSafTree(tree, bytes)) return true
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            writeMediaStoreDownloadsQ(bytes)
        } else {
            writeLegacyDownloads(bytes)
        }
    }

    fun findLatestBackupJson(): BackupLookupResult? {
        val candidates = mutableListOf<Triple<Long, String, String>>()

        savedTreeUri()?.let { tree ->
            readFromSafTree(tree)?.let { (ts, raw, label) -> candidates += Triple(ts, raw, label) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            readFromMediaStoreQ(MediaStore.Downloads.EXTERNAL_CONTENT_URI)
                ?.let { candidates += it }
        }
        readFromMediaStoreFiles()?.let { candidates += it }
        readFromLegacyDirectories()?.let { candidates += it }

        return candidates
            .sortedByDescending { it.first }
            .firstOrNull { (_, raw, _) -> isValidBeatsBackupJson(raw) }
            ?.let { (_, raw, label) -> BackupLookupResult(raw, label) }
    }

    private fun isValidBeatsBackupJson(raw: String): Boolean {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return false
        val hasPayload = root.has("settings") || root.has("playlists") || root.has("favorites") ||
            root.has("onlineFavorites") || root.has("audioFx")
        return hasPayload && importSettingsJson(raw) != null
    }

    private fun writeToSafTree(treeUri: Uri, bytes: ByteArray): Boolean = runCatching {
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
        val existingUri = findChildDocument(treeUri, childrenUri, AUTO_BACKUP_FILENAME)
        val targetUri = existingUri
            ?: DocumentsContract.createDocument(resolver, parentDocUri, "application/json", AUTO_BACKUP_FILENAME)
            ?: return false

        resolver.openOutputStream(targetUri, "wt")?.use { out ->
            out.write(bytes)
            out.flush()
            return true
        }
        false
    }.getOrDefault(false)

    private fun findChildDocument(treeUri: Uri, childrenUri: Uri, name: String): Uri? {
        val proj = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME
        )
        resolver.query(childrenUri, proj, null, null, null)?.use { c ->
            val idC = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameC = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            while (c.moveToNext()) {
                if (idC >= 0 && nameC >= 0 && c.getString(nameC) == name) {
                    return DocumentsContract.buildDocumentUriUsingTree(treeUri, c.getString(idC))
                }
            }
        }
        return null
    }

    private fun readFromSafTree(treeUri: Uri): Triple<Long, String, String>? = runCatching {
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
        val proj = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        val matches = mutableListOf<Triple<Long, Uri, String>>()
        resolver.query(childrenUri, proj, null, null, null)?.use { c ->
            val idC = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameC = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val modC = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            while (c.moveToNext()) {
                if (idC < 0 || nameC < 0) continue
                val name = c.getString(nameC).orEmpty()
                if (name == AUTO_BACKUP_FILENAME || name == MANUAL_BACKUP_FILENAME) {
                    val ts = if (modC >= 0) c.getLong(modC) else 0L
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, c.getString(idC))
                    matches += Triple(ts, docUri, name)
                }
            }
        }
        matches.sortedByDescending { it.first }.firstNotNullOfOrNull { (ts, uri, name) ->
            val raw = resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return@firstNotNullOfOrNull null
            if (isValidBeatsBackupJson(raw)) Triple(ts, raw, "backup folder ($name)") else null
        }
    }.getOrNull()

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun writeMediaStoreDownloadsQ(bytes: ByteArray): Boolean {
        val existingUri = findOrLoadMediaStoreUriQ()
        if (existingUri != null) {
            val overwrote = runCatching {
                resolver.openOutputStream(existingUri, "wt")?.use { out ->
                    out.write(bytes)
                    out.flush()
                    true
                } ?: false
            }.getOrDefault(false)
            if (overwrote) return true
            // Stale entry or removed externally; drop reference before recreating cleanly
            runCatching { resolver.delete(existingUri, null, null) }
            prefs.edit().remove(KEY_MEDIASTORE_URI).apply()
        }

        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, AUTO_BACKUP_FILENAME)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$BACKUP_SUBDIR")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val inserted = runCatching {
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)
        }.getOrNull() ?: return false

        val ok = runCatching {
            resolver.openOutputStream(inserted, "wt")?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: error("Cannot write backup stream")
            val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(inserted, ready, null, null)
            true
        }.getOrDefault(false)

        if (ok) {
            prefs.edit().putString(KEY_MEDIASTORE_URI, inserted.toString()).apply()
        } else {
            runCatching { resolver.delete(inserted, null, null) }
        }
        return ok
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun findOrLoadMediaStoreUriQ(): Uri? {
        val cached = prefs.getString(KEY_MEDIASTORE_URI, null)?.let(Uri::parse)
        if (cached != null) {
            val exists = runCatching {
                resolver.query(cached, arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { it.moveToFirst() }
            }.getOrDefault(false)
            if (exists == true) return cached
        }
        val proj = arrayOf(MediaStore.MediaColumns._ID)
        val sel = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        val args = arrayOf(AUTO_BACKUP_FILENAME, "${Environment.DIRECTORY_DOWNLOADS}/$BACKUP_SUBDIR%")
        val uri = runCatching {
            resolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, proj, sel, args, null)?.use { c ->
                if (c.moveToFirst()) {
                    val id = c.getLong(c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID))
                    ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)
                } else {
                    null
                }
            }
        }.getOrNull()
        if (uri != null) {
            prefs.edit().putString(KEY_MEDIASTORE_URI, uri.toString()).apply()
        }
        return uri
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun readFromMediaStoreQ(collection: Uri): Triple<Long, String, String>? = runCatching {
        val proj = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_MODIFIED
        )
        val sel = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? OR ${MediaStore.MediaColumns.DISPLAY_NAME} = ?"
        val args = arrayOf(AUTO_BACKUP_FILENAME, MANUAL_BACKUP_FILENAME)
        val sort = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
        resolver.query(collection, proj, sel, args, sort)?.use { c ->
            val idC = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val modC = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
            while (c.moveToNext()) {
                val uri = ContentUris.withAppendedId(collection, c.getLong(idC))
                val name = c.getString(nameC).orEmpty()
                val raw = resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: continue
                if (isValidBeatsBackupJson(raw)) {
                    val ts = if (modC >= 0) c.getLong(modC) * 1000L else 0L
                    if (name == AUTO_BACKUP_FILENAME) {
                        prefs.edit().putString(KEY_MEDIASTORE_URI, uri.toString()).apply()
                    }
                    return@runCatching Triple(ts, raw, "Downloads/$BACKUP_SUBDIR/$name")
                }
            }
        }
        null
    }.getOrNull()

    private fun readFromMediaStoreFiles(): Triple<Long, String, String>? = runCatching {
        val filesUri = MediaStore.Files.getContentUri("external")
        val proj = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_MODIFIED
        )
        val sel = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? OR ${MediaStore.MediaColumns.DISPLAY_NAME} = ?"
        val args = arrayOf(AUTO_BACKUP_FILENAME, MANUAL_BACKUP_FILENAME)
        val sort = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
        resolver.query(filesUri, proj, sel, args, sort)?.use { c ->
            val idC = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val modC = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
            while (c.moveToNext()) {
                val uri = ContentUris.withAppendedId(filesUri, c.getLong(idC))
                val name = c.getString(nameC).orEmpty()
                val raw = resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: continue
                if (isValidBeatsBackupJson(raw)) {
                    val ts = if (modC >= 0) c.getLong(modC) * 1000L else 0L
                    return@runCatching Triple(ts, raw, name)
                }
            }
        }
        null
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun writeLegacyDownloads(bytes: ByteArray): Boolean = runCatching {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), BACKUP_SUBDIR)
        if (!dir.exists() && !dir.mkdirs()) return false
        val target = File(dir, AUTO_BACKUP_FILENAME)
        FileOutputStream(target, false).use { out ->
            out.write(bytes)
            out.flush()
        }
        true
    }.getOrDefault(false)

    @Suppress("DEPRECATION")
    private fun readFromLegacyDirectories(): Triple<Long, String, String>? = runCatching {
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val documents = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        val candidates = listOf(
            File(File(downloads, BACKUP_SUBDIR), AUTO_BACKUP_FILENAME),
            File(File(downloads, BACKUP_SUBDIR), MANUAL_BACKUP_FILENAME),
            File(downloads, AUTO_BACKUP_FILENAME),
            File(downloads, MANUAL_BACKUP_FILENAME),
            File(File(documents, BACKUP_SUBDIR), AUTO_BACKUP_FILENAME),
            File(File(documents, BACKUP_SUBDIR), MANUAL_BACKUP_FILENAME)
        )
        candidates
            .filter { it.isFile && it.canRead() }
            .sortedByDescending { it.lastModified() }
            .firstNotNullOfOrNull { f ->
                val raw = runCatching { f.readText(Charsets.UTF_8) }.getOrNull() ?: return@firstNotNullOfOrNull null
                if (isValidBeatsBackupJson(raw)) Triple(f.lastModified(), raw, f.name) else null
            }
    }.getOrNull()
}
