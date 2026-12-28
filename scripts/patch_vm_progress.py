#!/usr/bin/env python3
"""Patch PlayerViewModel: structured ImportProgress with per-file updates."""
p = '/home/z/my-project/android/app/src/main/java/com/musicplayer/app/viewmodel/PlayerViewModel.kt'
src = open(p).read()
fails = []

def rep(old, new):
    global src
    if old not in src:
        fails.append(old[:80])
        return
    src = src.replace(old, new, 1)

# ---- 1. Data types next to ImportFolderRef ----
rep(
"""/** A user-imported (whitelisted) folder shown in Library settings. */
data class ImportFolderRef(val uriKey: String, val label: String)""",
"""/** A user-imported (whitelisted) folder shown in Library settings. */
data class ImportFolderRef(val uriKey: String, val label: String)

/** Phase of an import/refresh operation — drives the progress card UI. */
enum class ImportPhase { WORKING, NOTICE }

/**
 * Live status of a library import or refresh, surfaced by the progress card
 * on Home and Library. `total == 0` while sources are still being enumerated
 * (bar runs indeterminate); once known, `processed` counts files whose
 * metadata has been read and `currentFile` names the one being read now.
 */
data class ImportProgress(
    val phase: ImportPhase,
    val label: String,
    val processed: Int = 0,
    val total: Int = 0,
    val currentFile: String? = null,
)""",
)

# ---- 2. State flow type + helper ----
rep(
"""    private val _scanProgress = MutableStateFlow<String?>(null)
    val scanProgress: StateFlow<String?> = _scanProgress.asStateFlow()""",
"""    private val _scanProgress = MutableStateFlow<ImportProgress?>(null)
    val scanProgress: StateFlow<ImportProgress?> = _scanProgress.asStateFlow()

    /** Publishes a structured progress snapshot for the progress card. */
    private fun setImportProgress(
        label: String,
        processed: Int = 0,
        total: Int = 0,
        currentFile: String? = null,
        phase: ImportPhase = ImportPhase.WORKING,
    ) {
        _scanProgress.value = ImportProgress(phase, label, processed, total, currentFile)
    }""",
)

# ---- 3. importFromFolder: indeterminate seed ----
rep(
"""            _scanProgress.value = "Importing folder…\"""",
"""            setImportProgress("Importing folder…")""",
)

# ---- 4. importFiles: per-file determinate progress ----
rep(
"""            _scanProgress.value = "Importing ${uris.size} file(s)…\"""",
"""            setImportProgress("Importing files…")""",
)
rep(
"""                val imported = withContext(Dispatchers.IO) {
                    uris.mapNotNull { uri ->
                        val name = queryDisplayName(uri)
                        val mime = appContext.contentResolver.getType(uri)
                        if (isAudioDocument(name, mime)) buildTrackFromUri(uri, name) else null
                    }
                }""",
"""                val imported = withContext(Dispatchers.IO) {
                    val total = uris.size
                    val tracks = mutableListOf<Track>()
                    uris.forEachIndexed { index, uri ->
                        val name = queryDisplayName(uri)
                        val mime = appContext.contentResolver.getType(uri)
                        if (isAudioDocument(name, mime)) tracks.add(buildTrackFromUri(uri, name))
                        setImportProgress("Importing files…", index + 1, total, name)
                    }
                    tracks
                }""",
)

# ---- 5. rescanImported seed (determinate numbers arrive from collectWhitelistedTracks) ----
rep(
"""            _scanProgress.value = "Refreshing imported sources…\"""",
"""            setImportProgress("Refreshing imported sources…")""",
)

# ---- 6. collectWhitelistedTracks: two-pass with live progress ----
rep(
"""    private suspend fun collectWhitelistedTracks(): List<Track> = withContext(Dispatchers.IO) {
        val repo = LibraryRepository.get(appContext)
        val tracks = LinkedHashMap<String, Track>()
        repo.readImportFolders().forEach { key ->
            runCatching { importTree(Uri.parse(key)) }.getOrDefault(emptyList()).forEach { t ->
                tracks[t.id] = t
            }
        }
        repo.readImportFiles().forEach { key ->
            val uri = Uri.parse(key)
            // Reachability probe: display name query fails if the document
            // is gone or the grant was revoked.
            val name = runCatching { queryDisplayName(uri) }.getOrNull() ?: return@forEach
            if (isAudioDocument(name, appContext.contentResolver.getType(uri))) {
                runCatching { buildTrackFromUri(uri, name) }.getOrNull()?.let { t ->
                    tracks[t.id] = t
                }
            }
        }
        tracks.values.toList()
    }""",
"""    private suspend fun collectWhitelistedTracks(): List<Track> = withContext(Dispatchers.IO) {
        val repo = LibraryRepository.get(appContext)
        val label = "Refreshing imported sources…"
        // Pass 1 — discover every whitelisted source's audio documents up
        // front so the progress bar is determinate from the first file.
        val docs = mutableListOf<Pair<Uri, String>>()
        repo.readImportFolders().forEach { key ->
            runCatching { discoverAudioDocs(Uri.parse(key)) }
                .getOrDefault(emptyList()).forEach { docs.add(it) }
        }
        repo.readImportFiles().forEach { key ->
            val uri = Uri.parse(key)
            // Reachability probe: display name query fails if the document
            // is gone or the grant was revoked.
            val name = runCatching { queryDisplayName(uri) }.getOrNull() ?: return@forEach
            if (isAudioDocument(name, appContext.contentResolver.getType(uri))) {
                docs.add(uri to name)
            }
        }
        // Pass 2 — read metadata with live progress; unreadable files are
        // skipped so one bad document cannot drop the whole source.
        val tracks = LinkedHashMap<String, Track>()
        val total = docs.size
        setImportProgress(label, 0, total, null)
        docs.forEachIndexed { index, (uri, name) ->
            runCatching { buildTrackFromUri(uri, name) }.getOrNull()?.let { t ->
                tracks[t.id] = t
            }
            setImportProgress(label, index + 1, total, name)
        }
        tracks.values.toList()
    }""",
)

# ---- 7. mergeImported: NOTICE phase + auto-clear ----
rep(
"""        if (imported.isEmpty()) {
            _scanProgress.value = "No audio files found in selection"
            return
        }""",
"""        if (imported.isEmpty()) {
            setImportProgress(
                "No audio files found in selection",
                phase = ImportPhase.NOTICE,
            )
            // Notices are transient: clear automatically if nothing replaces.
            delay(4000)
            if (_scanProgress.value?.label == "No audio files found in selection") {
                _scanProgress.value = null
            }
            return
        }""",
)

# ---- 8. importTree: two-pass (discover → build with progress) ----
rep(
"""    /**
     * Depth-first walk of a SAF document tree collecting audio tracks.
     * Guards ([MAX_IMPORT_ENTRIES], [MAX_IMPORT_TRACKS]) keep runaway trees
     * from blocking the import forever.
     */
    private fun importTree(treeUri: Uri): List<Track> {
        val resolver = appContext.contentResolver
        val rootDocId: String = DocumentsContract.getTreeDocumentId(treeUri)
        val found = mutableListOf<Track>()
        val pending = ArrayDeque<String>()
        pending.addLast(rootDocId)
        var visited = 0

        while (pending.isNotEmpty() && found.size < MAX_IMPORT_TRACKS) {
            val parentDocId = pending.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
                ?: continue
            val cursor = resolver.query(childrenUri, null, null, null, null) ?: continue
            cursor.use { c ->
                val idCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                if (idCol < 0) return found
                while (c.moveToNext() && found.size < MAX_IMPORT_TRACKS) {
                    if (++visited > MAX_IMPORT_ENTRIES) return found
                    val docId = c.getString(idCol) ?: continue
                    val name = if (nameCol >= 0) c.getString(nameCol) else null
                    val mime = if (mimeCol >= 0) c.getString(mimeCol) else null
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        pending.addLast(docId)
                    } else if (isAudioDocument(name, mime)) {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        found.add(buildTrackFromUri(docUri, name))
                    }
                }
            }
        }
        return found
    }""",
"""    /**
     * Two-pass import of one SAF folder (subfolders included): enumerate the
     * audio documents first — cheap cursor walk — then read each file's
     * metadata while reporting live progress, so the progress card shows a
     * real fraction instead of a stuck spinner. Guards ([MAX_IMPORT_ENTRIES],
     * [MAX_IMPORT_TRACKS]) keep runaway trees from blocking the import.
     */
    private fun importTree(treeUri: Uri): List<Track> =
        buildTracksWithProgress("Importing folder…", discoverAudioDocs(treeUri))

    /**
     * Breadth-first walk of a SAF document tree collecting audio
     * (document, name) pairs. Metadata is deliberately NOT read here — this
     * pass only counts what will be imported.
     */
    private fun discoverAudioDocs(treeUri: Uri): List<Pair<Uri, String>> {
        val resolver = appContext.contentResolver
        val rootDocId: String = DocumentsContract.getTreeDocumentId(treeUri)
        val docs = mutableListOf<Pair<Uri, String>>()
        val pending = ArrayDeque<String>()
        pending.addLast(rootDocId)
        var visited = 0

        while (pending.isNotEmpty() && docs.size < MAX_IMPORT_TRACKS) {
            val parentDocId = pending.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
                ?: continue
            val cursor = resolver.query(childrenUri, null, null, null, null) ?: continue
            cursor.use { c ->
                val idCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                if (idCol < 0) return docs
                while (c.moveToNext() && docs.size < MAX_IMPORT_TRACKS) {
                    if (++visited > MAX_IMPORT_ENTRIES) return docs
                    val docId = c.getString(idCol) ?: continue
                    val name = if (nameCol >= 0) c.getString(nameCol) else null
                    val mime = if (mimeCol >= 0) c.getString(mimeCol) else null
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        pending.addLast(docId)
                    } else if (name != null && isAudioDocument(name, mime)) {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        docs.add(docUri to name)
                    }
                }
            }
        }
        return docs
    }

    /**
     * Reads metadata for every discovered document while publishing live
     * progress — `processed / total` plus the file name being read now.
     */
    private fun buildTracksWithProgress(
        label: String,
        docs: List<Pair<Uri, String>>,
    ): List<Track> {
        val total = docs.size
        setImportProgress(label, 0, total, null)
        val tracks = mutableListOf<Track>()
        docs.forEachIndexed { index, (uri, name) ->
            runCatching { buildTrackFromUri(uri, name) }.getOrNull()?.let { tracks.add(it) }
            setImportProgress(label, index + 1, total, name)
        }
        return tracks
    }""",
)

open(p, 'w').write(src)
if fails:
    print("MISSED PATTERNS:")
    for f in fails:
        print("  -", f)
else:
    print("all patterns applied")
