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

  override fun attachBaseContext(base: android.content.Context) {
    super.attachBaseContext(NexoLocale.wrap(base))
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
