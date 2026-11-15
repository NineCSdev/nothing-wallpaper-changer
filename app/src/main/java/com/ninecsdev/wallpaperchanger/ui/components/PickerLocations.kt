package com.ninecsdev.wallpaperchanger.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import java.io.File

private const val EXTERNAL_STORAGE = "com.android.externalstorage.documents"
private const val PICTURES = "primary:Pictures"

/** Where the app's exports are saved by default, so restores look there first too */
private val DOWNLOADS_URI = DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE, "primary:Download")

/** Where folder collections usually live, so folder pickers start there */
val PICTURES_URI: Uri = DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE, PICTURES)

/**
 * Where to start re-picking a restored folder collection: the folder the archive recorded, else one in
 * Pictures named after the collection, else Pictures.
 */
fun restoredFolderPickerStart(archivedTreeUri: String?, collectionName: String): Uri {
    val archived = archivedTreeUri?.toUri()
        ?.takeIf { it.authority == EXTERNAL_STORAGE }
        ?.let { runCatching { DocumentsContract.getTreeDocumentId(it) }.getOrNull() }
    return listOfNotNull(archived, "$PICTURES/$collectionName")
        .firstOrNull { folderExists(it) }
        ?.let { DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE, it) }
        ?: PICTURES_URI
}

/** [documentId] is `<volume>:<path>`, the volume being `primary` or a removable card's id. */
private fun folderExists(documentId: String): Boolean {
    val volume = documentId.substringBefore(':')
    val root = if (volume == "primary") Environment.getExternalStorageDirectory() else File("/storage", volume)
    return File(root, documentId.substringAfter(':')).isDirectory
}

class CreateDocumentInDownloads(mimeType: String) :
    ActivityResultContracts.CreateDocument(mimeType) {
    override fun createIntent(context: Context, input: String): Intent =
        super.createIntent(context, input).putExtra(DocumentsContract.EXTRA_INITIAL_URI, DOWNLOADS_URI)
}

class OpenDocumentInDownloads : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).putExtra(DocumentsContract.EXTRA_INITIAL_URI, DOWNLOADS_URI)
}
