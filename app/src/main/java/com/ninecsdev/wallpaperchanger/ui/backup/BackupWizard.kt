package com.ninecsdev.wallpaperchanger.ui.backup

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ninecsdev.wallpaperchanger.R
import com.ninecsdev.wallpaperchanger.data.backup.BackupImportFailure
import com.ninecsdev.wallpaperchanger.data.backup.BackupImportPlan
import com.ninecsdev.wallpaperchanger.data.backup.BackupImportProgress
import com.ninecsdev.wallpaperchanger.data.backup.BackupImportSummary
import com.ninecsdev.wallpaperchanger.data.backup.BackupManifest
import com.ninecsdev.wallpaperchanger.data.backup.BackupMode
import com.ninecsdev.wallpaperchanger.data.backup.FolderPrompt
import com.ninecsdev.wallpaperchanger.ui.designsystem.NothingButton
import com.ninecsdev.wallpaperchanger.ui.designsystem.NothingButtonVariant
import com.ninecsdev.wallpaperchanger.ui.designsystem.NothingProgressBar
import com.ninecsdev.wallpaperchanger.ui.designsystem.StatusLed
import com.ninecsdev.wallpaperchanger.ui.theme.CardCornerRadius
import com.ninecsdev.wallpaperchanger.ui.theme.NothingBlack
import com.ninecsdev.wallpaperchanger.ui.theme.NothingPanel
import com.ninecsdev.wallpaperchanger.ui.theme.NothingPanelBorder
import com.ninecsdev.wallpaperchanger.ui.theme.NothingRed
import com.ninecsdev.wallpaperchanger.ui.theme.NothingType
import com.ninecsdev.wallpaperchanger.ui.theme.NothingWhite
import com.ninecsdev.wallpaperchanger.ui.theme.WallpaperChangerTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Every step before [BackupImportStep.Working] is a question: backing out changes nothing, and each says so. */
@Composable
internal fun BackupWizard(
    step: BackupImportStep,
    actions: BackupImportActions,
    onChooseArchive: () -> Unit,
    onPickFolder: (FolderPrompt) -> Unit,
    onStartService: () -> Unit,
    onFinish: () -> Unit
) {
    when (step) {
        BackupImportStep.Reading -> {
            Status(stringResource(R.string.backup_import_reading))
            SafeToLeave()
        }
        is BackupImportStep.Review -> ReviewStep(step.plan, actions::onReviewConfirmed, onChooseArchive)
        is BackupImportStep.Folder -> FolderStep(step, onPickFolder, actions::onFolderSkipped)
        is BackupImportStep.Working -> WorkingStep(step.progress)
        is BackupImportStep.Done -> DoneStep(step, actions, onStartService, onFinish)
        is BackupImportStep.Failed -> FailedStep(step.failure, onFinish)
    }
}

private fun totalSteps(plan: BackupImportPlan) = if (plan.folders.isEmpty()) 2 else 3

@Composable
private fun ReviewStep(plan: BackupImportPlan, onConfirm: () -> Unit, onChooseArchive: () -> Unit) {
    Meta(stringResource(R.string.backup_import_step, 1, totalSteps(plan)))
    Title(stringResource(R.string.backup_import_review_title), NothingRed)
    Body(
        stringResource(
            R.string.backup_import_review_body,
            pluralStringResource(R.plurals.backup_import_collections, plan.collections, plan.collections),
            pluralStringResource(R.plurals.backup_import_images, plan.images, plan.images)
        )
    )
    MetaBlock {
        // Which file this is, because two backups of the same install differ in nothing else on screen.
        if (plan.archiveName != null) {
            Meta(stringResource(R.string.backup_import_review_file, plan.archiveName))
        }
        Meta(stringResource(R.string.backup_import_review_meta, formatDate(plan.manifest.exportedAt)))
        Meta(
            stringResource(
                if (plan.manifest.mode == BackupMode.PORTABLE) R.string.backup_import_review_portable
                else R.string.backup_import_review_device
            )
        )
    }
    SafeToLeave()
    NothingButton(
        text = stringResource(R.string.backup_import_review_continue),
        onClick = onConfirm
    )
    NothingButton(
        text = stringResource(R.string.backup_import_choose_different),
        onClick = onChooseArchive,
        variant = NothingButtonVariant.SECONDARY
    )
}

@Composable
private fun FolderStep(
    step: BackupImportStep.Folder,
    onPickFolder: (FolderPrompt) -> Unit,
    onSkip: () -> Unit
) {
    Meta(stringResource(R.string.backup_import_step_folder, 2, 3, step.index, step.total))
    Title(stringResource(R.string.backup_import_folder_title), NothingWhite)
    Body(
        stringResource(
            R.string.backup_import_folder_body,
            step.prompt.name,
            pluralStringResource(R.plurals.backup_import_images, step.prompt.images, step.prompt.images)
        )
    )
    if (step.prompt.bundledImages > 0) {
        Text(
            text = stringResource(R.string.backup_import_folder_bundled_warning, step.prompt.bundledImages),
            style = NothingType.caption,
            color = NothingRed
        )
    }
    SafeToLeave()
    NothingButton(
        text = stringResource(R.string.backup_import_folder_pick),
        onClick = { onPickFolder(step.prompt) }
    )
    NothingButton(
        text = stringResource(R.string.backup_import_folder_skip),
        onClick = onSkip,
        variant = NothingButtonVariant.SECONDARY
    )
}

@Composable
private fun WorkingStep(progress: BackupImportProgress) {
    Status(stringResource(R.string.backup_import_working, progress.done, progress.total))
    NothingProgressBar(done = progress.done, total = progress.total)
}

@Composable
private fun DoneStep(
    step: BackupImportStep.Done,
    actions: BackupImportActions,
    onStartService: () -> Unit,
    onFinish: () -> Unit
) {
    val summary = step.summary
    Title(stringResource(R.string.backup_import_done_title), NothingWhite)
    Body(
        stringResource(
            R.string.backup_import_done_body,
            pluralStringResource(R.plurals.backup_import_collections, summary.collections, summary.collections),
            pluralStringResource(R.plurals.backup_import_images, summary.images, summary.images)
        )
    )
    // Wrapped only when there is something to wrap: an empty block would still take a gap.
    if (summary.unavailable > 0 || summary.skippedCollections > 0) {
        MetaBlock {
            if (summary.unavailable > 0) {
                Meta(stringResource(R.string.backup_import_done_unavailable, summary.unavailable))
            }
            if (summary.skippedCollections > 0) {
                Meta(stringResource(R.string.backup_import_done_skipped, summary.skippedCollections))
            }
        }
    }
    step.archive?.let { fate ->
        ArchiveQuestion(fate, summary.skippedCollections, actions::onArchiveKept, actions::onArchiveDeleted)
    }
    NothingButton(
        text = stringResource(R.string.backup_import_start_service),
        onClick = {
            onStartService()
            onFinish()
        }
    )
    NothingButton(
        text = stringResource(R.string.backup_import_finish),
        onClick = onFinish,
        variant = NothingButtonVariant.SECONDARY
    )
}

/** Never blocks the exits below it: leaving without an answer keeps the archive. */
@Composable
private fun ArchiveQuestion(fate: ArchiveFate, skippedCollections: Int, onKeep: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CardCornerRadius))
            .background(NothingPanel)
            .border(1.dp, NothingPanelBorder, RoundedCornerShape(CardCornerRadius))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        when (fate) {
            is ArchiveFate.Asking -> {
                Title(stringResource(R.string.backup_import_archive_question), NothingWhite)
                when {
                    // The skipped collections exist nowhere else now
                    skippedCollections > 0 -> Text(
                        text = pluralStringResource(R.plurals.backup_import_archive_skipped_warning, skippedCollections, skippedCollections),
                        style = NothingType.caption,
                        color = NothingRed
                    )
                    fate.sizeBytes != null -> Body(
                        stringResource(R.string.backup_import_archive_frees, Formatter.formatShortFileSize(context, fate.sizeBytes))
                    )
                }
                fate.name?.let { Meta(it) }
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NothingButton(
                        text = stringResource(R.string.backup_import_archive_keep),
                        onClick = onKeep,
                        modifier = Modifier.weight(1f),
                        variant = NothingButtonVariant.SECONDARY
                    )
                    NothingButton(
                        text = stringResource(R.string.backup_import_archive_delete),
                        onClick = onDelete,
                        modifier = Modifier.weight(1f),
                        variant = NothingButtonVariant.DANGER
                    )
                }
            }
            ArchiveFate.Kept -> ArchiveOutcome(NothingWhite, stringResource(R.string.backup_import_archive_kept))
            is ArchiveFate.Deleted -> ArchiveOutcome(
                NothingRed,
                fate.sizeBytes?.let { stringResource(R.string.backup_import_archive_deleted_freed, Formatter.formatShortFileSize(context, it)) }
                    ?: stringResource(R.string.backup_import_archive_deleted)
            )
            ArchiveFate.DeleteFailed -> ArchiveOutcome(NothingWhite, stringResource(R.string.backup_import_archive_delete_failed))
        }
    }
}

@Composable
private fun ArchiveOutcome(led: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatusLed(color = led, isPulsing = false, modifier = Modifier.size(8.dp))
        Body(text)
    }
}

@Composable
private fun FailedStep(failure: BackupImportFailure, onFinish: () -> Unit) {
    Title(stringResource(R.string.backup_import_failed_title), NothingRed)
    Body(
        when (failure) {
            BackupImportFailure.NotAnArchive -> stringResource(R.string.backup_import_failed_not_archive)
            is BackupImportFailure.NewerFormat -> stringResource(R.string.backup_import_failed_newer)
            is BackupImportFailure.Malformed -> stringResource(R.string.backup_import_failed_malformed)
            BackupImportFailure.Incomplete -> stringResource(R.string.backup_import_failed_incomplete)
            BackupImportFailure.Interrupted -> stringResource(R.string.backup_import_failed_interrupted)
            is BackupImportFailure.NotEnoughSpace -> stringResource(
                R.string.backup_import_failed_space,
                Formatter.formatFileSize(LocalContext.current, failure.neededBytes)
            )
            is BackupImportFailure.Unexpected -> stringResource(R.string.backup_import_failed_unexpected)
        }
    )

    if (failure != BackupImportFailure.Interrupted) {
        Meta(stringResource(R.string.backup_import_nothing_changed))
    }

    NothingButton(
        text = stringResource(R.string.backup_import_finish),
        onClick = onFinish,
        variant = NothingButtonVariant.SECONDARY
    )
}

@Composable
private fun SafeToLeave() = Meta(stringResource(R.string.backup_import_safe_to_leave))

@Composable
private fun Title(text: String, color: Color) {
    Text(text = text, style = NothingType.titleCaps, color = color)
}

@Composable
private fun Body(text: String) {
    Text(text = text, style = NothingType.caption, color = NothingWhite.copy(alpha = 0.75f))
}

@Composable
private fun MetaBlock(content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
}

@Composable
private fun Meta(text: String) {
    Text(text = text, style = NothingType.caption, color = NothingWhite.copy(alpha = 0.4f))
}

@Composable
private fun Status(text: String) {
    Text(text = text, style = NothingType.overline, color = NothingWhite)
}

private fun formatDate(epochMillis: Long): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()))

/** Shared with [BackupScreen]'s previews so the two can't drift. */
private val PreviewManifest = BackupManifest(
    exportedAt = 1_757_000_000_000,
    collections = emptyList(),
    files = emptyList(),
    memberships = emptyList(),
    exclusions = emptyList()
)

internal val PreviewImportPlan = BackupImportPlan(
    manifest = PreviewManifest,
    archiveName = "NWall-backup-2026-09-12.nwcbak",
    collections = 4,
    images = 312,
    folders = emptyList()
)

private val PreviewFolderPrompt = FolderPrompt(
    collectionIndex = 0,
    name = "Cyberpunk",
    rootUri = "content://com.android.externalstorage.documents/tree/primary%3APictures",
    images = 84,
    bundledImages = 12,
    folderKey = "cyberpunk"
)

private val PreviewPortablePlan = PreviewImportPlan.copy(
    manifest = PreviewManifest.copy(mode = BackupMode.PORTABLE),
    folders = List(2) { PreviewFolderPrompt }
)

internal object PreviewImportActions : BackupImportActions {
    override fun onArchivePicked(uri: String) {}
    override fun onReviewConfirmed() {}
    override fun onMediaAccessSettled() {}
    override fun onFolderPicked(treeUri: String) {}
    override fun onFolderSkipped() {}
    override fun onArchiveKept() {}
    override fun onArchiveDeleted() {}
    override fun onDismissed() {}
}

@Composable
private fun PreviewStep(step: BackupImportStep) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        BackupWizard(
            step = step,
            actions = PreviewImportActions,
            onChooseArchive = {},
            onPickFolder = {},
            onStartService = {},
            onFinish = {}
        )
    }
}

@Composable
private fun PreviewStack(content: @Composable ColumnScope.() -> Unit) {
    WallpaperChangerTheme {
        Column(
            modifier = Modifier
                .background(NothingBlack)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(32.dp),
            content = content
        )
    }
}
@Preview(name = "Wizard · questions", backgroundColor = 0xFF000000)
@Preview(name = "Wizard · questions (es)", backgroundColor = 0xFF000000, locale = "es")
@Composable
private fun BackupWizardQuestionsPreview() = PreviewStack {
    PreviewStep(BackupImportStep.Reading)
    PreviewStep(BackupImportStep.Review(PreviewImportPlan))
    PreviewStep(BackupImportStep.Review(PreviewPortablePlan))
}

/*@Preview(name = "Wizard · folders", backgroundColor = 0xFF000000)
@Preview(name = "Wizard · questions (es)", backgroundColor = 0xFF000000, locale = "es")
@Composable
private fun BackupWizardFolderPreview() = PreviewStack {
    // Bundled images make skipping cost something, and the warning appears.
    PreviewStep(BackupImportStep.Folder(PreviewFolderPrompt, index = 1, total = 2))
    // Nothing bundled: skipping loses only the references, and there's no warning.
    PreviewStep(
        BackupImportStep.Folder(
            PreviewFolderPrompt.copy(name = "Monochrome", images = 31, bundledImages = 0),
            index = 2,
            total = 2
        )
    )
}

@Preview(name = "Wizard · outcomes", backgroundColor = 0xFF000000)
@Preview(name = "Wizard · questions (es)", backgroundColor = 0xFF000000, locale = "es")
@Composable
private fun BackupWizardOutcomePreview() = PreviewStack {
    PreviewStep(BackupImportStep.Working(BackupImportProgress(done = 128, total = 312)))
    // Indeterminate: the archive is open but its image count isn't known yet.
    PreviewStep(BackupImportStep.Working(BackupImportProgress(done = 0, total = 0)))
    PreviewStep(
        BackupImportStep.Done(
            BackupImportSummary(collections = 4, images = 312, unavailable = 0, skippedCollections = 0),
            ArchiveFate.Asking(name = PreviewImportPlan.archiveName, sizeBytes = 1_400_000_000)
        )
    )
    PreviewStep(
        BackupImportStep.Done(
            BackupImportSummary(collections = 4, images = 312, unavailable = 0, skippedCollections = 0),
            ArchiveFate.Deleted(sizeBytes = 1_400_000_000)
        )
    )
    // Both caveats at once, which is the tallest this step gets.
    PreviewStep(
        BackupImportStep.Done(
            BackupImportSummary(collections = 3, images = 228, unavailable = 17, skippedCollections = 1),
            ArchiveFate.Asking(name = PreviewImportPlan.archiveName, sizeBytes = 1_400_000_000)
        )
    )
}

@Preview(name = "Wizard · failures", backgroundColor = 0xFF000000, heightDp = 1400)
@Composable
private fun BackupWizardFailurePreview() = PreviewStack {
    PreviewStep(BackupImportStep.Failed(BackupImportFailure.NotAnArchive))
    PreviewStep(BackupImportStep.Failed(BackupImportFailure.NewerFormat(formatVersion = 2)))
    PreviewStep(BackupImportStep.Failed(BackupImportFailure.Malformed(detail = "manifest.json")))
    PreviewStep(BackupImportStep.Failed(BackupImportFailure.Incomplete))
    // The only failure that doesn't get to say nothing was changed.
    PreviewStep(BackupImportStep.Failed(BackupImportFailure.Interrupted))
    PreviewStep(
        BackupImportStep.Failed(
            BackupImportFailure.NotEnoughSpace(
                neededBytes = 412L * 1024 * 1024,
                freeBytes = 90L * 1024 * 1024
            )
        )
    )
    PreviewStep(BackupImportStep.Failed(BackupImportFailure.Unexpected(detail = "IOException")))
}
*/