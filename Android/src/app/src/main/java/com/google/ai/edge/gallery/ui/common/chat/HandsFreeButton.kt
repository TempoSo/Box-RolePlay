package com.google.ai.edge.gallery.ui.common.chat

import android.Manifest
import android.content.Context
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
) {
  val context = LocalContext.current
  val dictate: HoldToDictateViewModel = hiltViewModel()
  val dictadoLocal: AsrDictationViewModel = hiltViewModel()
  val dictadoWhisper: WhisperDictationViewModel = hiltViewModel()
  val dictadoParakeet: SherpaOfflineDictationViewModel = hiltViewModel()
  var activo by remember { mutableStateOf(false) }
  var esperando by remember { mutableStateOf(false) }
  var reiniciando by remember { mutableStateOf(false) }
  val ttsSpeaking by TtsManager.speaking.collectAsState()

  fun usaModeloLocal(): Boolean = dictadoLocal.disponible()

  fun usaWhisper(): Boolean =
    SttModels.engine(context) == SttEngine.WHISPER && dictadoWhisper.disponible()

  fun usaParakeet(): Boolean =
    SttModels.engine(context) == SttEngine.PARAKEET && dictadoParakeet.disponible()

  fun avisarStatus(mensaje: String) {
    onStatus(mensaje)
    if (!autoSend && mensaje.isNotBlank()) {
      Toast.makeText(context, mensaje, Toast.LENGTH_SHORT).show()
    }
  }

  fun entregar(texto: String) {
    if (autoSend) {
      if (com.google.ai.edge.gallery.data.characters.CallGuard.isNoiseTranscript(texto)) {
        // «mm», «eh» o silencio transcrito como muletilla: no es un turno. Se relanza el micro
        // sin enviar nada al modelo (si no, se dispara una respuesta a un ruido).
        Log.i("AGHandsFree", "Se ignora una transcripción de ruido: «${texto.take(30)}»")
        onStatus("")
        VoiceLatency.descartar()
        esperando = true
        return
      }
      onStatus("")
      VoiceLatency.vozTerminada()
      esperando = true
      onTranscript(texto)
      VoiceLatency.enviado()
    } else {
      // Dictado: el texto se queda en el campo para editar o enviar; no se manda solo.
      VoiceLatency.descartar()
      activo = false
      esperando = false
      onActiveChanged(false)
      dictadoLocal.pausar()
      dictadoWhisper.detener()
      dictadoParakeet.detener()
      dictate.stopHandsFree()
      if (texto.isNotBlank()) onDictation(texto)
    }
  }

  fun iniciarParakeet(): Boolean =
    dictadoParakeet.iniciar(
      onUtterance = { texto ->
        // El micrófono se cierra mientras el personaje piensa y habla; el modelo sigue cargado.
        dictadoParakeet.detener()
        entregar(texto)
      },
      onError = { mensaje ->
        Log.e("AGHandsFree", mensaje)
        activo = false
        esperando = false
        onActiveChanged(false)
        dictadoParakeet.detener()
      },
      onStatus = { mensaje ->
        if (mensaje.isNotBlank()) {
          Toast.makeText(context, mensaje, Toast.LENGTH_SHORT).show()
        }
      },
    )

  fun iniciarWhisper(): Boolean =
    dictadoWhisper.iniciar(
      onUtterance = { texto ->
        entregar(texto)
      },
      onError = { mensaje ->
        Log.e("AGHandsFree", mensaje)
        activo = false
        esperando = false
        onActiveChanged(false)
        dictadoWhisper.detener()
      },
      onStatus = { mensaje -> avisarStatus(mensaje) },
      onAmplitude = { level -> onAmplitude(level / 65_535f) },
    )

  fun iniciarLocal(): Boolean =
    dictadoLocal.iniciar(
      onPartial = { texto -> onPartial(texto) },
      onUtterance = { texto ->
        // El micrófono se cierra mientras el personaje piensa y habla: si no, se oiría a sí mismo.
        dictadoLocal.pausar()
        entregar(texto)
      },
      onError = { mensaje ->
        Log.e("AGHandsFree", mensaje)
        activo = false
        esperando = false
        onActiveChanged(false)
        dictadoLocal.detener()
        onPartial("")
      },
      onStatus = { mensaje -> avisarStatus(mensaje) },
      onAmplitude = { level -> onAmplitude(level / 65_535f) },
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
      onAmplitudeChanged = { level -> onAmplitude(level / 100f) },
      onError = {
        activo = false
        esperando = false
        onActiveChanged(false)
        dictate.stopHandsFree()
      },
    )
  }

  fun iniciar() {
    esperando = false
    // Al dictar, si el personaje estaba hablando, se corta para no capturar su voz.
    if (!autoSend) TtsManager.stop()
    if (usaWhisper() && iniciarWhisper()) {
      activo = true
      onActiveChanged(true)
      return
    }
    if (usaParakeet() && iniciarParakeet()) {
      activo = true
      onActiveChanged(true)
      return
    }
    if (usaModeloLocal() && iniciarLocal()) {
      activo = true
      onActiveChanged(true)
      return
    }
    if (!autoSend) {
      // Sin modelo local no hay dictado fiable: se avisa en vez de abrir el reconocedor del sistema
      // en bucle (el sistema es para el botón de conversación).
      android.widget.Toast.makeText(
        context,
        "Dictado local no disponible: descarga un modelo en «Voz a texto».",
        android.widget.Toast.LENGTH_LONG,
      ).show()
      activo = false
      onActiveChanged(false)
      return
    }
    iniciarSistema()
    activo = true
    onActiveChanged(true)
  }

  fun parar() {
    activo = false
    esperando = false
    onActiveChanged(false)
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

  LaunchedEffect(activo, esperando, inProgress, ttsSpeaking) {
    if (autoSend && !reiniciando && HandsFreePolicy.debeReiniciar(activo, esperando, inProgress, ttsSpeaking)) {
      reiniciando = true
      try {
        // Pequeña pausa para no relanzar el reconocedor justo al cerrarse el anterior. En modo
        // pro se espera un poco más para dejar arrancar los turnos de grupo/encadenado.
        delay(restartDelayMs)
        if (inProgress || ttsSpeaking) {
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
    modifier = modifier,
    colors =
      IconButtonDefaults.iconButtonColors(
        containerColor =
          if (activo) MaterialTheme.colorScheme.primaryContainer
          else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor =
          if (activo) MaterialTheme.colorScheme.onPrimaryContainer
          else MaterialTheme.colorScheme.onSurfaceVariant,
      ),
  ) {
    Icon(
      imageVector = if (activo) Icons.Rounded.MicOff else Icons.Rounded.Mic,
      contentDescription =
        if (activo) "Detener dictado"
        else if (autoSend) "Conversación manos libres"
        else "Dictar en el mensaje",
    )
  }
}

private fun tienePermiso(context: Context): Boolean =
  ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
    android.content.pm.PackageManager.PERMISSION_GRANTED
