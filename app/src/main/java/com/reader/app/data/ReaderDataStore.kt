package com.reader.app.data

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore

/**
 * Единое хранилище настроек, прогресса чтения и заметок.
 * Должно быть одно на процесс: DataStore не допускает два экземпляра на один файл.
 */
internal val Context.readerDataStore by preferencesDataStore(name = "reader")
