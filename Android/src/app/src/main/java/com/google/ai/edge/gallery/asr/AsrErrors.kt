package com.google.ai.edge.gallery.asr

/**
 * El audio no tenía voz o el modelo no reconoció nada. Se usa en lugar de comparar textos de
 * error para que el modo continuo ignore segmentos vacíos en cualquier idioma de la interfaz.
 */
class AsrEmptyTranscriptionException(message: String) : IllegalStateException(message)
