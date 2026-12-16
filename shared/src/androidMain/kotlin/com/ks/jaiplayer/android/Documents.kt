package com.ks.jaiplayer.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.jaiplayer.player.naturalNameOrder
import com.ks.jaiplayer.player.PrivateLinks
import com.ks.jaiplayer.player.FolderEntry
import com.ks.jaiplayer.player.FolderSource

/** Files through the Storage Access Framework: names, folders (series) and lasting access. */
internal object Documents {
    private val mediaMime = Regex("^(video|audio)/.*")

    /** Keeps read access after a restart, so recent files and series still open. */
    fun keepAccess(context: Context, uri: Uri) {
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    fun mediaRef(context: Context, uri: Uri, title: String? = null): MediaRef {
        val address = uri.toString()
        title?.takeIf { it.isNotBlank() }?.let { return MediaRef(address, it) }
        // A private stream link is named without its secrets (AST-034): never by a token or the whole address.
        if (PrivateLinks.isPrivate(address)) return MediaRef(address, PrivateLinks.safeName(address) ?: "")
        return MediaRef(address, displayName(context, uri) ?: uri.lastPathSegment?.substringAfterLast('/') ?: address)
    }

    private fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    /**
     * The picked document tree as a [FolderSource] (AST-037): each folder is one provider query, made on the caller's thread
     * (the scanner's I/O thread); a folder the provider will not list throws, so it counts as unread, never as empty.
     */
    fun folderSource(context: Context, tree: Uri): FolderSource = FolderSource { documentId ->
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        val cursor = context.contentResolver.query(children, columns, null, null, null)
            ?: throw java.io.IOException("the provider did not list a folder")
        cursor.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2).orEmpty()
                    val isFolder = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    val uri = if (isFolder) "" else DocumentsContract.buildDocumentUriUsingTree(tree, id).toString()
                    add(FolderEntry(id, name, isFolder, !isFolder && mediaMime.matches(mime), uri))
                }
            }
        }
    }

    /** The picked folder's name for messages: its display name, else the end of its document ID. */
    fun folderName(context: Context, tree: Uri): String {
        val root = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull().orEmpty()
        return runCatching { displayName(context, DocumentsContract.buildDocumentUriUsingTree(tree, root)) }.getOrNull()
            ?: root.substringAfterLast(':').substringAfterLast('/').ifBlank { root }
    }

    fun exists(context: Context, media: MediaRef): Boolean = runCatching {
        val uri = Uri.parse(media.uri)
        if (uri.scheme == "file") return java.io.File(uri.path.orEmpty()).isFile
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { it.count > 0 } ?: false
    }.getOrDefault(false)

    /**
     * Where the file is: for a media-library URI (content://media/…, the TV browser and many
     * hand-offs) its folder, else the folder part of its document id.
     */
    fun location(context: Context, media: MediaRef): String {
        val uri = Uri.parse(media.uri)
        if (uri.authority == MediaStore.AUTHORITY && Build.VERSION.SDK_INT >= 29) {
            runCatching {
                context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.RELATIVE_PATH), null, null, null)?.use {
                    if (it.moveToFirst()) return it.getString(0).orEmpty().trimEnd('/')
                }
            }
        }
        val id = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return uri.path?.substringBeforeLast('/').orEmpty()
        return id.substringAfter(':', id).substringBeforeLast('/', "")
    }
}
