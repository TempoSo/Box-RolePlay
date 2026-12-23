package com.google.ai.edge.gallery.di

import android.content.Context
import com.google.ai.edge.gallery.data.local.NexoChatDatabase
import com.google.ai.edge.gallery.data.local.dao.CharacterDao
import com.google.ai.edge.gallery.data.local.dao.ConversationDao
import com.google.ai.edge.gallery.data.local.dao.MessageDao
import com.google.ai.edge.gallery.data.local.dao.MemoryDao
import com.google.ai.edge.gallery.data.local.dao.MemoryGraphDao
import com.google.ai.edge.gallery.data.local.dao.PersonaDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): NexoChatDatabase {
        return NexoChatDatabase.getInstance(context)
    }

    @Provides
    fun provideConversationDao(db: NexoChatDatabase): ConversationDao = db.conversationDao()

    @Provides
    fun provideMessageDao(db: NexoChatDatabase): MessageDao = db.messageDao()

    @Provides
    fun provideCharacterDao(db: NexoChatDatabase): CharacterDao = db.characterDao()

    @Provides
    @Singleton
    fun providePersonaDao(db: NexoChatDatabase): PersonaDao = db.personaDao()

    @Provides
    fun provideMemoryDao(db: NexoChatDatabase): MemoryDao = db.memoryDao()

    @Provides
    fun provideMemoryGraphDao(db: NexoChatDatabase): MemoryGraphDao = db.memoryGraphDao()
}
