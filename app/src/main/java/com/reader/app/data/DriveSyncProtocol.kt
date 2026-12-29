package com.reader.app.data

/**
 * Общий протокол Google Drive-синхронизации для Android и десктопа:
 * имена файлов-снапшотов, чтение зашифрованных конвертов и слияние прогресса.
 * Формат данных в Drive не меняется.
 */
object DriveSyncProtocol {
    const val FILE_PREFIX = "murreader."
    const val KIND_LIBRARY = "library"
    const val KIND_SETTINGS = "settings"
    const val KIND_PROGRESS = "progress"
    const val KIND_STATS = "stats"
    const val KIND_NOTES = "notes"

    /** Имя файла-снапшота текущего устройства для категории. */
    fun fileName(kind: String, deviceId: String): String = "$FILE_PREFIX$kind.$deviceId.json"

    /** Относится ли файл к снапшотам категории другого устройства. */
    fun isRemoteKindFile(name: String, kind: String, deviceId: String): Boolean =
        name.startsWith("$FILE_PREFIX$kind.") &&
            name.endsWith(".json") &&
            name != fileName(kind, deviceId)

    /** Все варианты KOSync-идентификатора книги (содержимое и имя файла) для Drive. */
    fun documentIds(book: Book, file: java.io.File): List<String> {
        if (!file.isFile) return emptyList()
        return (
            KosyncDocument.documentIds(book, file, KosyncChecksum.Content) +
                KosyncDocument.documentIds(book, file, KosyncChecksum.FileName)
            ).distinct()
    }

    /** Расшифровывает JSON-конверт и проверяет ожидаемый вид данных. */
    fun decryptEnvelope(text: String, password: String?, expectedKind: String): SyncEnvelopeData {
        val envelope = DriveSyncCrypto.decodeEnvelope(text)
        val data = DriveSyncCrypto.decryptEnvelope(envelope, password)
        if (data.kind != expectedKind) {
            throw SyncDecryptionException("Неожиданный тип файла синхронизации: ${data.kind}")
        }
        return data
    }

    /**
     * Читает и расшифровывает чужие снапшоты нужного вида. Ошибка отдельного
     * файла не отменяет остальные: она передаётся в [onError] и файл пропускается.
     */
    fun readEnvelopeData(
        files: List<DriveSyncFile>,
        kind: String,
        deviceId: String,
        password: String?,
        downloadText: (String) -> String,
        onError: (Exception) -> Unit = {},
    ): List<SyncEnvelopeData> = files
        .filter { isRemoteKindFile(it.name, kind, deviceId) }
        .sortedBy { it.name }
        .mapNotNull { file ->
            try {
                decryptEnvelope(downloadText(file.id), password, kind)
            } catch (e: Exception) {
                onError(e)
                null
            }
        }

    /** Полезная нагрузка чужих снапшотов нужного вида. */
    fun readPayloads(
        files: List<DriveSyncFile>,
        kind: String,
        deviceId: String,
        password: String?,
        downloadText: (String) -> String,
        onError: (Exception) -> Unit = {},
    ): List<String> = readEnvelopeData(files, kind, deviceId, password, downloadText, onError)
        .map { it.payload }

    /**
     * Объединяет записи прогресса, считая одной книгой записи с общим id книги
     * или общим хэшем документа (у Android и десктопа разные локальные id).
     */
    fun mergeProgressRecords(
        local: List<SyncProgressRecord>,
        remotes: List<List<SyncProgressRecord>>,
    ): List<SyncProgressRecord> {
        val all = local + remotes.flatten()
        if (all.isEmpty()) return emptyList()
        val parent = IntArray(all.size) { it }
        fun find(index: Int): Int {
            var current = index
            while (parent[current] != current) current = parent[current]
            var compress = index
            while (parent[compress] != compress) {
                val next = parent[compress]
                parent[compress] = current
                compress = next
            }
            return current
        }
        for (i in all.indices) {
            for (j in i + 1 until all.size) {
                if (SyncMerge.progressMatches(all[i], all[j])) {
                    val a = find(i)
                    val b = find(j)
                    if (a != b) parent[b] = a
                }
            }
        }
        return all.indices.groupBy(::find).values.map { indices ->
            val group = indices.map { all[it] }
            val newest = group.maxBy { it.updatedAt }
            newest.copy(
                documents = group.flatMap { it.documents }.distinct(),
                scrollPosition = group.filter { it.scrollPosition != null }
                    .maxByOrNull { it.updatedAt }?.scrollPosition,
                pagePosition = group.filter { it.pagePosition != null }
                    .maxByOrNull { it.updatedAt }?.pagePosition,
                percent = newest.percent,
            )
        }
    }
}
