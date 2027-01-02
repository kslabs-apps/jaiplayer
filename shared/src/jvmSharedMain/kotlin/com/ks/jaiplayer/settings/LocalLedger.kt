package com.ks.jaiplayer.settings

import com.ks.utility.journal.EventCode
import com.ks.utility.journal.LedgerConstants
import com.ks.utility.journal.LedgerStore
import com.ks.utility.journal.NoteKind
import java.nio.file.Path

/**
 * Thread-safe local zero-network issue ledger for JaiPlayer (Spec 96 §2, Spec 103 A7).
 *
 * Writes two JSONL files inside [ledgerDir] (`<app_data_dir>/ledger/`):
 * - `fault-journal.jsonl`: typed [EventCode] counters + anonymized duration buckets, 15-day
 *   rolling prune, 5 MiB cap, toggleable Off switch in Settings.
 * - `user-notes.jsonl`: 1-tap offline notes (`Bug` | `UxPolish` | `Idea`, `status: "open"`),
 *   never auto-pruned at 15 days, guarded against pasted secrets/credentials.
 */
class LocalLedger(
    private val ledgerDir: Path,
    private val settings: SettingsStore,
    private val version: String,
    private val platform: String,
    private val appId: String = APP_ID,
    private val nowSecs: () -> Long = { System.currentTimeMillis() / 1_000L },
) : IssueLedger {
    private val lock = Any()

    override val journalEnabled: Boolean
        get() = synchronized(lock) {
            settings.getString(FAULT_JOURNAL_ENABLED_KEY)?.toBooleanStrictOrNull() ?: true
        }

    override fun setJournalEnabled(enabled: Boolean) {
        synchronized(lock) {
            settings.putString(FAULT_JOURNAL_ENABLED_KEY, enabled.toString())
        }
    }

    override fun recordFault(event: LedgerEvent, durationMs: Long?) {
        synchronized(lock) {
            val enabled = settings.getString(FAULT_JOURNAL_ENABLED_KEY)?.toBooleanStrictOrNull() ?: true
            if (!enabled) return
            val ts = nowSecs()
            val code = event.toEventCode()
            runCatching {
                val journal = LedgerStore.loadFaultJournal(ledgerDir, ts, journalEnabled = true)
                if (durationMs != null) {
                    journal.recordDuration(ts, code, durationMs)
                } else {
                    journal.record(ts, code)
                }
                LedgerStore.saveFaultJournal(ledgerDir, journal)
            }
        }
    }

    override fun submitNote(kind: LedgerNoteKind, text: String, screenId: String): NoteSubmitResult {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return NoteSubmitResult.Empty
        if (containsLikelySecret(trimmed)) return NoteSubmitResult.RejectedSecret
        return synchronized(lock) {
            val ts = nowSecs()
            runCatching {
                val notes = LedgerStore.loadUserNotes(ledgerDir)
                val added = notes.add(
                    nowSecs = ts,
                    kind = kind.toNoteKind(),
                    text = trimmed,
                    app = appId,
                    version = version,
                    platform = platform,
                    screenId = screenId.ifBlank { "settings" },
                ) ?: return@runCatching NoteSubmitResult.Empty
                LedgerStore.saveUserNotes(ledgerDir, notes)
                NoteSubmitResult.Saved(added.id)
            }.getOrDefault(NoteSubmitResult.Failed)
        }
    }

    override fun openNoteCount(): Int = synchronized(lock) {
        runCatching { LedgerStore.loadUserNotes(ledgerDir).openNotes().size }.getOrDefault(0)
    }

    override fun faultCount(): Int = synchronized(lock) {
        runCatching { LedgerStore.loadFaultJournal(ledgerDir, nowSecs(), journalEnabled = true).entries.size }.getOrDefault(0)
    }

    companion object {
        const val APP_ID: String = "jaiplayer"
        const val LEDGER_DIR_NAME: String = LedgerConstants.LEDGER_DIR_NAME
        const val FAULT_JOURNAL_ENABLED_KEY: String = "ledger.faultJournalEnabled"

        private val privateKeyPattern = Regex("""-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----""")
        private val authHeaderPattern = Regex("""(?i)\b(?:bearer|basic)\s+[A-Za-z0-9._~+/=-]{16,}""")
        private val knownTokenPrefixPattern = Regex(
            """\b(?:ghp_[A-Za-z0-9]{20,}|gho_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|AIza[0-9A-Za-z_-]{20,}|sk-[A-Za-z0-9_-]{20,}|xox[baprs]-[A-Za-z0-9-]{16,}|AKIA[0-9A-Z]{16})\b""",
        )
        private val jwtPattern = Regex("""\beyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\b""")
        private val urlWithCredentialsPattern = Regex("""(?i)\bhttps?://[^/\s:@]+:[^/\s@]{4,}@""")
        private val credentialPairPattern = Regex(
            """(?i)\b(?:api[_-]?key|password|passwd|client[_-]?secret|access[_-]?token|auth[_-]?token|secret|token)\s*[:=]\s*['"]?[A-Za-z0-9._~+/=-]{8,}""",
        )

        /**
         * Rejects pasted credentials, tokens, private keys, and URLs with embedded passwords
         * before anything is written to `user-notes.jsonl`.
         */
        fun containsLikelySecret(text: String): Boolean {
            if (text.isBlank()) return false
            return privateKeyPattern.containsMatchIn(text) ||
                authHeaderPattern.containsMatchIn(text) ||
                knownTokenPrefixPattern.containsMatchIn(text) ||
                jwtPattern.containsMatchIn(text) ||
                urlWithCredentialsPattern.containsMatchIn(text) ||
                credentialPairPattern.containsMatchIn(text)
        }
    }
}

private fun LedgerEvent.toEventCode(): EventCode = when (this) {
    LedgerEvent.SlowOpenMs -> EventCode.SlowOpenMs
    LedgerEvent.DecodeFallback -> EventCode.DecodeFallback
    LedgerEvent.OpPermissionDenied -> EventCode.OpPermissionDenied
    LedgerEvent.OpInvalidName -> EventCode.OpInvalidName
    LedgerEvent.OpSourceChanged -> EventCode.OpSourceChanged
}

private fun LedgerNoteKind.toNoteKind(): NoteKind = when (this) {
    LedgerNoteKind.Bug -> NoteKind.Bug
    LedgerNoteKind.UxPolish -> NoteKind.UxPolish
    LedgerNoteKind.Idea -> NoteKind.Idea
}
