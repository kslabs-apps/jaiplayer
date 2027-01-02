package com.ks.jaiplayer.settings

/** Category for a 1-tap offline user note in `user-notes.jsonl` (Spec 96 §2). */
enum class LedgerNoteKind {
    Bug,
    UxPolish,
    Idea,
}

/**
 * Privacy-safe fault event codes recorded by JaiPlayer (zero paths, zero filenames, zero PII).
 * Maps to `com.ks.utility.journal.EventCode` in `jvmSharedMain`.
 */
enum class LedgerEvent {
    SlowOpenMs,
    DecodeFallback,
    OpPermissionDenied,
    OpInvalidName,
    OpSourceChanged,
}

/** Outcome of attempting to save a 1-tap offline user note. */
sealed interface NoteSubmitResult {
    data class Saved(val noteId: String) : NoteSubmitResult
    data object Empty : NoteSubmitResult
    data object RejectedSecret : NoteSubmitResult
    data object Failed : NoteSubmitResult
}

/**
 * Multiplatform handle for JaiPlayer's offline issue ledger (Spec 96 §2).
 * Backed by [LocalLedger] on JVM platforms (Desktop, Android phone, Google TV).
 */
interface IssueLedger {
    val journalEnabled: Boolean

    fun setJournalEnabled(enabled: Boolean)

    fun recordFault(event: LedgerEvent, durationMs: Long? = null)

    fun submitNote(kind: LedgerNoteKind, text: String, screenId: String): NoteSubmitResult

    fun openNoteCount(): Int

    fun faultCount(): Int
}
