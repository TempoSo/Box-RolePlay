package com.google.ai.edge.gallery.ui.common.chat

import android.Manifest
import android.content.Context
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.asr.AsrDictationViewModel
import com.google.ai.edge.gallery.asr.SherpaOfflineDictationViewModel
import com.google.ai.edge.gallery.asr.SttEngine
import com.google.ai.edge.gallery.asr.SttModels
import com.google.ai.edge.gallery.asr.VoiceLatency
import com.google.ai.edge.gallery.asr.WhisperDictationViewModel
import com.google.ai.edge.gallery.tts.TtsManager
import com.google.ai.edge.gallery.ui.common.textandvoiceinput.HoldToDictateViewModel
import kotlinx.coroutines.delay

/**
 * Botón de conversación manos libres: un toque empieza a escuchar, cada transcripción se envía como
 * mensaje y, cuando el modelo termina y el TTS deja de hablar, vuelve a escuchar sin tocar nada.
 * Un segundo toque corta el bucle y la voz. Solo se usa en el chat de roleplay.
 *
 * Si hay un modelo de dictado local instalado (app «Voz a texto»), usa sherpa-onnx en streaming,
 * Whisper por turnos o Parakeet según el motor elegido: en streaming los parciales se ven en el
 * campo y en los modelos por turnos el texto llega al callar. Si no, cae al reconocimiento del
 * sistema, que necesita conexión.
 */
@Composable
fun HandsFreeButton(
  enabled: Boolean,
  inProgress: Boolean,
  onTranscript: (String) -> Unit,
  modifier: Modifier = Modifier,
  onPartial: (String) -> Unit = {},
  /** true = conversación manos libres (auto-envía); false = dictado al campo (no envía). */
  autoSend: Boolean = true,
  /** Texto final del dictado cuando [autoSend] es false. */
  onDictation: (String) -> Unit = {},
  /** Arranca solo al entrar (modo pro). */
  autoStart: Boolean = false,
  /** Espera antes de volver a escuchar; en modo pro cubre los turnos de grupo/encadenado. */
  restartDelayMs: Long = 350,
  /** Avisa si el micrófono está escuchando o parado. */
  onActiveChanged: (Boolean) -> Unit = {},
  /** Estado del motor de dictado (cargando, transcribiendo…) para el modo pro. */
  onStatus: (String) -> Unit = {},
  /** Amplitud de la voz (0..1) para el orbe/visualizador. */
  onAmplitude: (Float) -> Unit = {},
  /**
   * Voz detectada en el micrófono antes de transcribir (aecActiva, nivel 0..1). El modo llamada
   * lo usa para barge-in inmediato mientras el personaje piensa o habla.
   */
  onSpeechStarted: (aecActive: Boolean, level: Float) -> Unit = { _, _ -> },
  /**
   * Interrupción oral (modo llamada): el micrófono sigue escuchando mientras el modelo piensa o el
   * TTS habla, para cortar la respuesta con una pregunta nueva. En el chat normal se mantiene
   * pausado durante la respuesta para no capturarla.
   */
  bargeIn: Boolean = false,
  /**
   * Devuelve false para descartar la transcripción (p. ej. eco de la propia voz del TTS). El
   * segundo parámetro avisa de que la voz se captó mientras el TTS estaba hablando.
   */
  acceptTranscript: (String, Boolean) -> Boolean = { _, _ -> true },
  /** Botón e icono configurables para el dock grande del modo llamada. */
  buttonSize: Dp = 48.dp,
  iconSize: Dp = 24.dp,
  containerColor: Color? = null,
  contentColor: Color? = null,
) {
  val context = LocalContext.current
  val dictate: HoldToDictateViewModel = hiltViewModel()
  val dictadoLocal: AsrDictationViewModel = hiltViewModel()
  val dictadoWhisper: WhisperDictationViewModel = hiltViewModel()
  val dictadoParakeet: SherpaOfflineDictationViewModel = hiltViewModel()
  var activo by remember { mutableStateOf(false) }
  var esperando by remember { mutableStateOf(false) }
  var reiniciando by remember { mutableStateOf(false) }
  /** La voz de este turno se captó mientras el TTS hablaba: hay que filtrar eco por texto. */
  var riesgoEco by remember { mutableStateOf(false) }
  val ttsSpeaking by TtsManager.speaking.collectAsState()
  // Refs: los callbacks que se registran en los motores ASR pueden dispararse composiciones
  // después; deben leer siempre la versión más reciente (eco, envío, estado…).
  val acceptRef = rememberUpdatedState(acceptTranscript)
  val onTranscriptRef = rememberUpdatedState(onTranscript)
  val onPartialRef = rememberUpdatedState(onPartial)
  val onStatusRef = rememberUpdatedState(onStatus)
  val onActiveRef = rememberUpdatedState(onActiveChanged)
  val onAmplitudeRef = rememberUpdatedState(onAmplitude)
  val onSpeechStartedRef = rememberUpdatedState(onSpeechStarted)
  val onDictationRef = rememberUpdatedState(onDictation)
  val autoSendRef = rememberUpdatedState(autoSend)

  fun usaModeloLocal(): Boolean = dictadoLocal.disponible()

  fun usaWhisper(): Boolean =
    SttModels.engine(context) == SttEngine.WHISPER && dictadoWhisper.disponible()

  fun usaParakeet(): Boolean =
    SttModels.engine(context) == SttEngine.PARAKEET && dictadoParakeet.disponible()

  /** Hay un motor de dictado local (sherpa/Whisper/Parakeet) que no pide foco de audio. */
  fun tieneAsrLocal(): Boolean = usaWhisper() || usaParakeet() || usaModeloLocal()

  fun avisarStatus(mensaje: String) {
    onStatusRef.value(mensaje)
    if (!autoSendRef.value && mensaje.isNotBlank()) {
      Toast.makeText(context, mensaje, Toast.LENGTH_SHORT).show()
    }
  }

  fun entregar(texto: String) {
    if (autoSend) {
      val capturadoMientrasHabla = riesgoEco
      riesgoEco = false
      if (com.google.ai.edge.gallery.data.characters.CallGuard.isNoiseTranscript(texto)) {
        // «mm», «eh» o silencio transcrito como muletilla: no es un turno. Se relanza el micro
        // sin enviar nada al modelo (si no, se dispara una respuesta a un ruido).
        Log.i("AGHandsFree", "Se ignora una transcripción de ruido: «${texto.take(30)}»")
        onStatusRef.value("")
        VoiceLatency.descartar()
        esperando = true
        return
      }
      if (!acceptRef.value(texto, capturadoMientrasHabla)) {
        // Eco de la propia voz del personaje mientras el TTS sigue hablando: se descarta y se
        // vuelve a escuchar sin cortar la respuesta.
        Log.i("AGHandsFree", "Se ignora un posible eco del TTS: «${texto.take(40)}»")
        onStatusRef.value("")
        VoiceLatency.descartar()
        esperando = true
        return
      }
      onStatusRef.value("")
      VoiceLatency.vozTerminada()
      esperando = true
      onTranscriptRef.value(texto)
      VoiceLatency.enviado()
    } else {
      // Dictado: el texto se queda en el campo para editar o enviar; no se manda solo.
      riesgoEco = false
      VoiceLatency.descartar()
      activo = false
      esperando = false
      onActiveRef.value(false)
      dictadoLocal.pausar()
      dictadoWhisper.detener()
      dictadoParakeet.detener()
      dictate.stopHandsFree()
      if (texto.isNotBlank()) onDictationRef.value(texto)
    }
  }

  fun iniciarParakeet(): Boolean {
    val continuo = autoSend && bargeIn
    return dictadoParakeet.iniciar(
      onUtterance = { texto ->
        // En modo llamada el micrófono sigue abierto (barge-in continuo); fuera de él se cierra
        // mientras el personaje piensa y habla, aunque el modelo sigue cargado.
        if (!continuo) dictadoParakeet.detener()
        entregar(texto)
      },
      onError = { mensaje ->
        Log.e("AGHandsFree", mensaje)
        activo = false
        esperando = false
        riesgoEco = false
        onActiveRef.value(false)
        dictadoParakeet.detener()
      },
      onStatus = { mensaje ->
        if (mensaje.isNotBlank()) {
          Toast.makeText(context, mensaje, Toast.LENGTH_SHORT).show()
        }
      },
      onAmplitude = { level -> onAmplitudeRef.value(level / 65_535f) },
      onSpeechStarted = { aec, level ->
        riesgoEco = TtsManager.speaking.value
        onSpeechStartedRef.value(aec, level)
      },
      continuo = continuo,
    )
  }

  fun iniciarWhisper(): Boolean =
    dictadoWhisper.iniciar(
      onUtterance = { texto ->
        entregar(texto)
      },
      onError = { mensaje ->
        Log.e("AGHandsFree", mensaje)
        activo = false
        esperando = false
        riesgoEco = false
        onActiveRef.value(false)
        dictadoWhisper.detener()
      },
      onStatus = { mensaje -> avisarStatus(mensaje) },
      onAmplitude = { level -> onAmplitudeRef.value(level / 65_535f) },
      onSpeechStarted = { aec, level ->
        riesgoEco = TtsManager.speaking.value
        onSpeechStartedRef.value(aec, level)
      },
      continuo = autoSend && bargeIn,
    )

  fun iniciarLocal(): Boolean =
    dictadoLocal.iniciar(
      onPartial = { texto -> onPartialRef.value(texto) },
      onUtterance = { texto ->
        // En modo llamada (barge-in) el micrófono sigue abierto y continuo: no se pierden las
        // primeras palabras de una interrupción ni las frases siguientes del usuario.
        if (!autoSend || !bargeIn) dictadoLocal.pausar()
        entregar(texto)
      },
      onError = { mensaje ->
        Log.e("AGHandsFree", mensaje)
        activo = false
        esperando = false
        riesgoEco = false
        onActiveRef.value(false)
        dictadoLocal.detener()
        onPartialRef.value("")
      },
      onStatus = { mensaje -> avisarStatus(mensaje) },
      onAmplitude = { level -> onAmplitudeRef.value(level / 65_535f) },
      onSpeechStarted = { aec, level ->
        riesgoEco = TtsManager.speaking.value
        onSpeechStartedRef.value(aec, level)
      },
      continuo = autoSend && bargeIn,
    )

  fun iniciarSistema() {
    dictate.startHandsFree(
      onDone = { texto ->
        if (texto.isBlank()) {
          dictate.restartListening()
        } else {
          entregar(texto)
        }
      },
      onAmplitudeChanged = { level -> onAmplitudeRef.value(level / 100f) },
      onError = {
        activo = false
        esperando = false
        onActiveRef.value(false)
        dictate.stopHandsFree()
      },
    )
  }

  fun iniciar() {
    esperando = false
    riesgoEco = false
    // Al dictar, si el personaje estaba hablando, se corta para no capturar su voz.
    if (!autoSend) TtsManager.stop()
    if (usaWhisper() && iniciarWhisper()) {
      activo = true
      onActiveRef.value(true)
      return
    }
    if (usaParakeet() && iniciarParakeet()) {
      activo = true
      onActiveRef.value(true)
      return
    }
    if (usaModeloLocal() && iniciarLocal()) {
      activo = true
      onActiveRef.value(true)
      return
    }
    if (!autoSend) {
      // Sin modelo local no hay dictado fiable: se avisa en vez de abrir el reconocedor del sistema
      // en bucle (el sistema es para el botón de conversación).
      android.widget.Toast.makeText(
        context,
        context.getString(R.string.common_local_dictation_unavailable),
        android.widget.Toast.LENGTH_LONG,
      ).show()
      activo = false
      onActiveRef.value(false)
      return
    }
    iniciarSistema()
    activo = true
    onActiveRef.value(true)
  }

  fun parar() {
    activo = false
    esperando = false
    riesgoEco = false
    onActiveRef.value(false)
    dictadoLocal.detener()
    dictadoWhisper.detener()
    dictadoParakeet.detener()
    dictate.stopHandsFree()
    TtsManager.stop()
  }

  val permisoLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
      if (concedido) iniciar() else parar()
    }

  fun alPulsar() {
    if (activo) {
      parar()
    } else if (tienePermiso(context)) {
      iniciar()
    } else {
      permisoLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
  }

  LaunchedEffect(Unit) {
    // Precarga el motor activo al abrir el chat: el primer turno no paga la carga del modelo.
    when {
      usaWhisper() -> dictadoWhisper.preparar(onStatus = { avisarStatus(it) })
      usaParakeet() -> dictadoParakeet.precargar(onStatus = { avisarStatus(it) })
      usaModeloLocal() -> dictadoLocal.precargar(onStatus = { avisarStatus(it) })
    }
  }

  LaunchedEffect(autoStart) {
    if (autoStart && !activo) {
      if (tienePermiso(context)) iniciar() else permisoLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
  }

  // El barge-in solo se hace con ASR local. Con el reconocedor del sistema (Google), cada
  // reinicio de escucha pide foco de audio y corta el TTS; además no está hecho para escucha
  // continua. En ese caso el micrófono se pausa mientras el personaje piensa o habla.
  val bargeInEfectivo = bargeIn && tieneAsrLocal()

  LaunchedEffect(activo, esperando, inProgress, ttsSpeaking, bargeInEfectivo) {
    if (autoSend && activo && !bargeInEfectivo && (inProgress || ttsSpeaking)) {
      // Cierra el micro sin tocar `activo` ni la voz: se reabrirá al terminar la respuesta.
      dictadoLocal.pausar()
      dictadoWhisper.detener()
      dictadoParakeet.detener()
      dictate.stopHandsFree()
      onPartialRef.value("")
      esperando = true
      return@LaunchedEffect
    }
    val debeReiniciar =
      if (bargeInEfectivo) activo && esperando
      else HandsFreePolicy.debeReiniciar(activo, esperando, inProgress, ttsSpeaking)
    if (autoSend && !reiniciando && debeReiniciar) {
      reiniciando = true
      try {
        // Pequeña pausa para no relanzar el reconocedor justo al cerrarse el anterior. En modo
        // pro se espera un poco más para dejar arrancar los turnos de grupo/encadenado.
        delay(restartDelayMs)
        if (!bargeInEfectivo && (inProgress || ttsSpeaking)) {
          // Otro personaje ha empezado a hablar; no se abre el micrófono.
        } else {
          iniciar()
        }
      } finally {
        reiniciando = false
      }
    }
  }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer =
      LifecycleEventObserver { _, evento ->
        // Si la app pasa a segundo plano, se corta el micrófono y la voz.
        if (evento == Lifecycle.Event.ON_STOP && activo) parar()
      }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      parar()
    }
  }

  IconButton(
    onClick = { alPulsar() },
    enabled = enabled,
    modifier = modifier.size(buttonSize),
    colors =
      IconButtonDefaults.iconButtonColors(
        containerColor =
          containerColor
            ?: if (activo) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor =
          contentColor
            ?: if (activo) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
      ),
  ) {
    Icon(
      imageVector = if (activo) Icons.Rounded.MicOff else Icons.Rounded.Mic,
      contentDescription =
        if (activo) stringResource(R.string.common_cd_stop_dictation)
        else if (autoSend) stringResource(R.string.common_cd_hands_free_conversation)
        else stringResource(R.string.common_cd_dictate_in_message),
      modifier = Modifier.size(iconSize),
    )
  }
}

private fun tienePermiso(context: Context): Boolean =
  ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
    android.content.pm.PackageManager.PERMISSION_GRANTED
