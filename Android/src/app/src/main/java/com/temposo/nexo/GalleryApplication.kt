/*
 * Copyright 2025 Google LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.temposo.nexo

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import com.google.ai.edge.gallery.data.DataStoreRepository
import com.google.ai.edge.gallery.i18n.NexoLocale
import com.google.ai.edge.gallery.security.OfflineMode
import com.google.ai.edge.gallery.security.SecurityAuditLog
import com.google.ai.edge.gallery.ui.theme.ThemeSettings
import com.google.firebase.FirebaseApp
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class GalleryApplication : Application() {

  @Inject lateinit var dataStoreRepository: DataStoreRepository

  private var baseForLocale: Context? = null
  private var localizedCode: String? = null
  private var localizedResources: Resources? = null
  private var resolvingResources = false

  override fun attachBaseContext(base: Context) {
    // El idioma se aplica en getResources(): así también cambia en caliente para los ViewModels y
    // objetos de proceso que guardan el contexto de la aplicación tras cambiar en Configuración.
    baseForLocale = base
    super.attachBaseContext(base)
  }

  override fun getResources(): Resources {
    val base = baseForLocale ?: return super.getResources()
    if (resolvingResources) return super.getResources()
    resolvingResources = true
    try {
      val code = runCatching { NexoLocale.saved(this) }.getOrDefault("")
      if (code.isEmpty()) return super.getResources()
      val cached = localizedResources
      if (cached != null && localizedCode == code) return cached
      val config = Configuration(base.resources.configuration)
      config.setLocales(LocaleList.forLanguageTags(code))
      val res = base.createConfigurationContext(config).resources
      localizedCode = code
      localizedResources = res
      return res
    } finally {
      resolvingResources = false
    }
  }

  override fun onCreate() {
    super.onCreate()
    com.google.ai.edge.gallery.data.LegacyDataMigration.run(this)
    com.google.ai.edge.gallery.data.characters.DiagLog.init(this)
    com.google.ai.edge.gallery.data.characters.PersistentLog.start(this)
    com.google.ai.edge.gallery.data.characters.LogExporter.installCrashRecorder(this)

    // Load saved theme.
    ThemeSettings.themeOverride.value = dataStoreRepository.readTheme()
    ThemeSettings.loadPalette(this)

    FirebaseApp.initializeApp(this)

    // Nexo: Initialize offline mode from saved preference
    OfflineMode.init(this)

    SecurityAuditLog.log(this, "APPLICATION_CREATED")
  }
}
