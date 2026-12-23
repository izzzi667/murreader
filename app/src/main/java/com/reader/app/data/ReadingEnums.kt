package com.reader.app.data

/**
 * Небольшие перечисления чтения, не зависящие от Android: их использует и
 * Android-приложение, и десктопная читалка.
 */

/** Что делать с примечаниями (сносками) при озвучке книги. */
enum class TtsNoteMode { Skip, SameVoice, LowerPitch }

/** Как показывать маркеры примечаний в тексте. */
enum class NoteDisplay { Superscript, Brackets, Hidden }
