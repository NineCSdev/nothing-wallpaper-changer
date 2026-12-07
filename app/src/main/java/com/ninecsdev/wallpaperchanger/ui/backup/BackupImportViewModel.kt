package com.ninecsdev.wallpaperchanger.ui.backup

import com.ninecsdev.wallpaperchanger.util.Log
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ninecsdev.wallpaperchanger.data.backup.BackupImportFailure
import com.ninecsdev.wallpaperchanger.data.backup.BackupImportPlan
import com.ninecsdev.wallpaperchanger.data.backup.BackupImportProgress
import com.ninecsdev.wallpaperchanger.data.backup.BackupRecordStore
import com.ninecsdev.wallpaperchanger.data.backup.BackupImporter
import com.ninecsdev.wallpaperchanger.data.backup.FolderDecision
import com.ninecsdev.wallpaperchanger.data.backup.ImportRefused
import com.ninecsdev.wallpaperchanger.data.source.WallpaperSources
import com.ninecsdev.wallpaperchanger.di.ApplicationScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The archive uri and every folder answer live in [SavedStateHandle], so decisions survive SAF round-trips.
 * The commit runs on [ApplicationScope]: a restore that has started destroying the old install must not
 * be abandoned when the user leaves the screen.
 */
@HiltViewModel
class BackupImportViewModel @Inject constructor(
    private val importer: BackupImporter,
    private val importRecord: BackupRecordStore,
    private val wallpaperSources: WallpaperSources,
    private val savedState: SavedStateHandle,
    @param:ApplicationScope private val applicationScope: CoroutineScope
) : ViewModel(), BackupImportActions {

    private companion object {
        const val TAG = "BackupImportViewModel"
        const val KEY_ARCHIVE = "backup_archive_uri"
        const val KEY_DECISIONS = "backup_folder_decisions"
        const val KEY_SPENT_ARCHIVE = "backup_spent_archive_uri"

        const val DECISION_SEPARATOR = '|'
        const val SKIPPED = ""
    }

    // Seeded from saved state rather than empty: a wizard that was mid-restore before a recreation
    // must not blink back to the Backup screen's own body while the manifest is re-read
    private val _uiState = MutableStateFlow(
        BackupImportUiState(step = savedState.get<String>(KEY_ARCHIVE)?.let { BackupImportStep.Reading })
    )
    val uiState: StateFlow<BackupImportUiState> = _uiState.asStateFlow()

    /** Held only for the life of this wizard; re-read from the archive after a recreation */
    private var plan: BackupImportPlan? = null

    init {
        // The question died with the process, and with it the reason to hold the grant
        releaseSpentArchive()
        savedState.get<String>(KEY_ARCHIVE)?.let { archive ->
            viewModelScope.launch {
                if (importRecord.isCommitting()) {
                    importRecord.setCommitting(false)
                    fail(ImportRefused(BackupImportFailure.Interrupted))
                } else {
                    readPlan(archive, resuming = true)
                }
            }
        }
    }

    override fun onArchivePicked(uri: String) {
        // "Choose a different file" swaps the archive in place, so we need to ask the decisions again
        val replaced = savedState.get<String>(KEY_ARCHIVE)?.takeIf { it != uri }
        savedState[KEY_ARCHIVE] = uri
        clearDecisions()
        viewModelScope.launch {
            replaced?.let {
                wallpaperSources.unpinGrant(it)
                runCatching { wallpaperSources.releasePersistedGrant(it) }
                    .onFailure { error -> Log.w(TAG, "Could not release the replaced archive's grant", error) }
            }
            // Persisting the grant is what lets the wizard survive the activity recreation a SAF
            // picker can cause. A provider that will not offer one costs us that, not the restore.
            runCatching { wallpaperSources.takePersistedGrant(uri, write = true) }
                .onFailure { Log.w(TAG, "No persistable grant for the chosen archive", it) }
            wallpaperSources.pinGrant(uri)
            readPlan(uri, resuming = false)
        }
    }

    private suspend fun readPlan(archive: String, resuming: Boolean) {
        _uiState.update { it.copy(step = BackupImportStep.Reading) }
        importer.readPlan(archive.toUri())
            .onSuccess { parsed ->
                plan = parsed
                // A recreation lands back wherever the answers so far put us, not at the start
                if (resuming && decisions().isNotEmpty()) advanceFromFolders(parsed) else review(parsed)
            }
            .onFailure { error -> fail(error) }
    }

    private fun review(parsed: BackupImportPlan) {
        _uiState.update { it.copy(step = BackupImportStep.Review(parsed)) }
    }

    override fun onReviewConfirmed() {
        _uiState.update { it.copy(needsMediaAccess = true) }
    }

    override fun onMediaAccessSettled() {
        _uiState.update { it.copy(needsMediaAccess = false) }
        plan?.let { advanceFromFolders(it) }
    }

    override fun onFolderPicked(treeUri: String) = decide(treeUri)

    override fun onFolderSkipped() = decide(SKIPPED)

    private fun decide(answer: String) {
        val current = (_uiState.value.step as? BackupImportStep.Folder) ?: return
        val recorded = savedState.get<ArrayList<String>>(KEY_DECISIONS) ?: ArrayList()

        // One question per archived folder, not per collection
        val sharing = plan?.folders.orEmpty()
            .filter { it.folderKey == current.prompt.folderKey }
            .map { it.collectionIndex }
        savedState[KEY_DECISIONS] = ArrayList(recorded + sharing.map { "$it$DECISION_SEPARATOR$answer" })
        plan?.let { advanceFromFolders(it) }
    }

    private fun advanceFromFolders(parsed: BackupImportPlan) {
        val decisions = decisions()
        val next = parsed.folders.indexOfFirst { it.collectionIndex !in decisions }
        if (next >= 0) {
            val answered = parsed.folders.filter { it.collectionIndex in decisions }.mapTo(mutableSetOf()) { it.folderKey }
            _uiState.update {
                it.copy(
                    step = BackupImportStep.Folder(
                        prompt = parsed.folders[next],
                        index = answered.size + 1,
                        total = parsed.folders.distinctBy { folder -> folder.folderKey }.size
                    )
                )
            }
        } else {
            begin(parsed, decisions)
        }
    }

    private fun begin(parsed: BackupImportPlan, decisions: Map<Int, FolderDecision>) {
        val archive = savedState.get<String>(KEY_ARCHIVE)?.toUri() ?: return
        _uiState.update { it.copy(step = BackupImportStep.Working(BackupImportProgress(0, 0))) }

        applicationScope.launch {
            val resolved = importer.resolve(archive, parsed.manifest, decisions)
                .getOrElse { error -> return@launch fail(error) }

            importer.commit(resolved) { progress ->
                _uiState.update { it.copy(step = BackupImportStep.Working(progress)) }
            }
                .onSuccess { summary ->
                    val question = if (importer.canDeleteArchive(archive)) {
                        ArchiveFate.Asking(parsed.archiveName, importer.archiveSize(archive))
                    } else {
                        null
                    }
                    // Saved state outlives the process, so a committed restore that is still
                    // resumable is one the next launch replays in full, unannounced
                    if (question != null) savedState[KEY_SPENT_ARCHIVE] = archive.toString()
                    releaseArchive(keepGrant = question != null)
                    _uiState.update { it.copy(step = BackupImportStep.Done(summary, question)) }
                }
                .onFailure { error -> fail(error) }
        }
    }

    private fun fail(error: Throwable) {
        Log.w(TAG, "Restore stopped", error)
        val failure = (error as? ImportRefused)?.failure ?: BackupImportFailure.Unexpected(error.message ?: error::class.java.simpleName)
        _uiState.update { it.copy(step = BackupImportStep.Failed(failure), needsMediaAccess = false) }
    }

    override fun onArchiveKept() {
        if (answerArchive(ArchiveFate.Kept)) releaseSpentArchive()
    }

    override fun onArchiveDeleted() {
        val archive = savedState.get<String>(KEY_SPENT_ARCHIVE) ?: return
        val asked = asking() ?: return
        // Taken before the delete starts, so a second tap finds nothing to delete
        savedState.remove<String>(KEY_SPENT_ARCHIVE)
        applicationScope.launch {
            val deleted = importer.deleteArchive(archive.toUri())
            answerArchive(if (deleted) ArchiveFate.Deleted(asked.sizeBytes) else ArchiveFate.DeleteFailed)
            // Deleting a document revokes every grant on it, so only the pin is left to undo
            if (deleted) wallpaperSources.unpinGrant(archive) else releaseGrant(archive)
        }
    }

    private fun asking(): ArchiveFate.Asking? = (_uiState.value.step as? BackupImportStep.Done)?.archive as? ArchiveFate.Asking

    private fun answerArchive(fate: ArchiveFate): Boolean {
        var answered = false
        _uiState.update { state ->
            val done = state.step as? BackupImportStep.Done
            if (done?.archive !is ArchiveFate.Asking) return@update state
            answered = true
            state.copy(step = done.copy(archive = fate))
        }
        return answered
    }

    override fun onDismissed() {
        if (_uiState.value.step is BackupImportStep.Working) return
        _uiState.value = BackupImportUiState()
        plan = null
        releaseArchive()
        releaseSpentArchive()
    }

    private fun releaseArchive(keepGrant: Boolean = false) {
        val archive = savedState.get<String>(KEY_ARCHIVE) ?: return
        savedState.remove<String>(KEY_ARCHIVE)
        clearDecisions()
        if (!keepGrant) applicationScope.launch { releaseGrant(archive) }
    }

    private fun releaseSpentArchive() {
        val archive = savedState.get<String>(KEY_SPENT_ARCHIVE) ?: return
        savedState.remove<String>(KEY_SPENT_ARCHIVE)
        applicationScope.launch { releaseGrant(archive) }
    }

    private suspend fun releaseGrant(archive: String) {
        wallpaperSources.unpinGrant(archive)
        wallpaperSources.releasePersistedGrant(archive)
    }

    private fun decisions(): Map<Int, FolderDecision> =
        savedState.get<ArrayList<String>>(KEY_DECISIONS).orEmpty().mapNotNull { recorded ->
            val index = recorded.substringBefore(DECISION_SEPARATOR).toIntOrNull() ?: return@mapNotNull null
            // A tree uri can hold the separator itself, so the answer is everything after the first.
            val answer = recorded.substringAfter(DECISION_SEPARATOR)
            index to if (answer == SKIPPED) FolderDecision.Skipped else FolderDecision.Picked(answer)
        }.toMap()

    private fun clearDecisions() {
        savedState.remove<ArrayList<String>>(KEY_DECISIONS)
    }
}
