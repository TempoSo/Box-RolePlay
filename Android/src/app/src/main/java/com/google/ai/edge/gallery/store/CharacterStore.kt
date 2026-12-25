package com.google.ai.edge.gallery.store

import android.content.Context
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.i18n.nexoText

import com.google.ai.edge.gallery.data.characters.CharacterCardException
import com.google.ai.edge.gallery.data.characters.CharacterCardParser
import com.google.ai.edge.gallery.data.characters.toEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/** Búsqueda y descarga de tarjetas de personaje de tiendas en línea. Bloqueante: llamar desde IO. */
object CharacterStore {
  private val json = Json { isLenient = true; ignoreUnknownKeys = true }

  /** Busca en Chub (la única tienda con búsqueda pública verificada). */
  fun search(q: StoreQuery, context: Context? = null): List<StoreCard> {
    val body = StoreHttp.get(ChubApi.searchUrl(q), "application/json", context).toString(Charsets.UTF_8)
    return ChubApi.parseSearch(body, q.nsfw)
  }

  /** Una página de resultados con el total (si Chub lo informa). */
  fun searchPage(q: StoreQuery, context: Context? = null): StorePage {
    val body = StoreHttp.get(ChubApi.searchUrl(q), "application/json", context).toString(Charsets.UTF_8)
    return StorePage(ChubApi.parseSearch(body, q.nsfw), ChubApi.parseTotal(body))
  }

  /** Bytes de la tarjeta (PNG con datos incrustados, o JSON) de un resultado de la búsqueda. */
  fun download(card: StoreCard, context: Context? = null): ByteArray = downloadTarget(LinkTarget(LinkTarget.Site.CHUB, card.id), context)

  /**
   * Prepara la ficha de una tarjeta ya descargada sin guardarla: el personaje devuelto no tiene id
   * ni avatar en disco, así que se puede mostrar al usuario antes de decidir si importa los bytes.
   */
  fun preview(card: StoreCard, bytes: ByteArray, context: Context? = null): StorePreview {
    val parsed = if (context != null) CharacterCardParser.parse(context, bytes) else CharacterCardParser.parse(bytes)
    return StorePreview(card, bytes, parsed.card.toEntity(id = "", avatarPath = ""))
  }

  /** Reconoce un enlace o ID pegado; lanza si no se entiende. */
  fun resolve(link: String, context: Context? = null): LinkTarget = StoreLinks.parse(link) ?: throw CharacterCardException(
    nexoText(
      context, R.string.store_err_unrecognized_link,
      "No reconozco eso. Vale un enlace o ID de Chub (usuario/proyecto), un lorebook de Chub, Pygmalion, RisuRealm, AI Character Cards (AICC/autor/tarjeta), JannyAI, Perchance o un enlace directo a .png/.json."
    )
  )

  /** Descarga un lorebook de Chub y lo convierte al formato de la app. */
  fun downloadLorebook(id: String, context: Context? = null): StoreLorebook {
    val info = json.parseToJsonElement(StoreHttp.get(StoreLinks.chubLorebookUrl(id), "application/json", context).toString(Charsets.UTF_8)).jsonObject
    val node = info["node"] as? JsonObject ?: throw CharacterCardException(
      nexoText(context, R.string.store_err_chub_no_lorebook, "Chub no encontró ese lorebook")
    )
    val pid = (node["id"] as? JsonPrimitive)?.contentOrNull ?: throw CharacterCardException(
      nexoText(context, R.string.store_err_chub_no_lorebook_id, "Chub no devolvió el lorebook")
    )
    val name = (node["name"] as? JsonPrimitive)?.contentOrNull ?: id.substringAfter('/')
    val raw = StoreHttp.get(StoreLinks.chubLorebookRawUrl(pid), "application/json", context).toString(Charsets.UTF_8)
    return LorebookConvert.fromWorldInfo(raw, name)?.copy(name = name)
      ?: throw CharacterCardException(
        nexoText(context, R.string.store_err_lorebook_empty, "El lorebook no tiene entradas con texto")
      )
  }

  /** Descarga desde un enlace pegado. Devuelve el sitio y los bytes; lanza si el enlace no se reconoce. */
  fun downloadLink(link: String, context: Context? = null): Pair<LinkTarget, ByteArray> {
    val target = resolve(link, context)
    if (target.site == LinkTarget.Site.CHUB_LORE) throw CharacterCardException(
      nexoText(context, R.string.store_err_is_lorebook, "Eso es un lorebook, no un personaje")
    )
    return target to downloadTarget(target, context)
  }

  private fun downloadTarget(t: LinkTarget, context: Context?): ByteArray =
    when (t.site) {
      LinkTarget.Site.CHUB -> {
        // 1) el PNG con la tarjeta v2; 2) si falla, la ficha de la API y su max_res_url.
        val png = runCatching { StoreHttp.get(ChubApi.pngUrl(t.id), context = context) }.getOrNull()
        if (png != null && valid(png)) png
        else {
          val detail = StoreHttp.get(ChubApi.detailUrl(t.id), "application/json", context).toString(Charsets.UTF_8)
          val url = ChubApi.parseMaxResUrl(detail) ?: throw CharacterCardException(
            nexoText(context, R.string.store_err_chub_no_card, "Chub no devolvió la tarjeta")
          )
          StoreHttp.get(url, context = context)
        }
      }
      LinkTarget.Site.PYGMALION -> {
        // La respuesta trae {"character": {...}}: se importa ese objeto como JSON de tarjeta.
        val root = json.parseToJsonElement(StoreHttp.get(StoreLinks.pygmalionUrl(t.id), "application/json", context).toString(Charsets.UTF_8)).jsonObject
        val card = root["character"] as? JsonObject ?: throw CharacterCardException(
          nexoText(context, R.string.store_err_pygmalion_no_character, "Pygmalion no devolvió el personaje")
        )
        card.toString().toByteArray()
      }
      LinkTarget.Site.RISU -> StoreHttp.get(StoreLinks.risuUrl(t.id), context = context)
      LinkTarget.Site.AICC -> StoreHttp.get(StoreLinks.aiccUrl(t.id), context = context)
      LinkTarget.Site.JANITOR -> {
        // Experimental: este servicio usa protección anti-bots y puede rechazar la app.
        val resp = json.parseToJsonElement(
          StoreHttp.postJson(StoreLinks.JANITOR_DOWNLOAD, """{"characterId":"${t.id}"}""", context).toString(Charsets.UTF_8)
        ).jsonObject
        val url = (resp["downloadUrl"] as? JsonPrimitive)?.contentOrNull
          ?: throw CharacterCardException(
            nexoText(
              context, R.string.store_err_janny_blocked,
              "JannyAI no permitió la descarga (protección anti-bots). Descarga el archivo desde el navegador e impórtalo desde Personajes."
            )
          )
        StoreHttp.get(url, context = context)
      }
      LinkTarget.Site.PERCHANCE -> {
        // Experimental: formato de Perchance deducido, sin verificar.
        val text = LorebookConvert.maybeGunzip(StoreHttp.get(StoreLinks.perchanceUrl(t.id), context = context)).toString(Charsets.UTF_8)
        (LorebookConvert.perchanceToCard(text) ?: throw CharacterCardException(
          nexoText(context, R.string.store_err_perchance_unreadable, "No pude leer ese personaje de Perchance")
        )).toByteArray()
      }
      LinkTarget.Site.CHUB_LORE -> throw CharacterCardException(
        nexoText(context, R.string.store_err_is_lorebook, "Eso es un lorebook, no un personaje")
      )
      LinkTarget.Site.DIRECT -> StoreHttp.get(t.id, context = context)
    }

  /** ¿Es una tarjeta que la app sabe leer? */
  private fun valid(bytes: ByteArray): Boolean = runCatching { CharacterCardParser.parse(bytes) }.isSuccess
}
