package com.kmail.thekami.di

import android.content.Context
import androidx.room.Room
import com.kmail.thekami.data.db.AccountDao
import com.kmail.thekami.data.db.CredentialDao
import com.kmail.thekami.data.db.FolderDao
import com.kmail.thekami.data.db.KmailDatabase
import com.kmail.thekami.data.db.MessageDao
import com.kmail.thekami.data.db.MIGRATION_1_2
import com.kmail.thekami.data.db.MIGRATION_2_3
import com.kmail.thekami.data.db.MIGRATION_3_4
import com.kmail.thekami.data.db.MIGRATION_4_5
import com.kmail.thekami.data.db.MIGRATION_5_6
import com.kmail.thekami.data.db.MIGRATION_6_7
import com.kmail.thekami.data.db.MIGRATION_7_8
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
    fun provideDatabase(@ApplicationContext context: Context): KmailDatabase =
        Room.databaseBuilder(context, KmailDatabase::class.java, "kmail.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
            .build()

    @Provides
    fun provideAccountDao(db: KmailDatabase): AccountDao = db.accountDao()

    @Provides
    fun provideFolderDao(db: KmailDatabase): FolderDao = db.folderDao()

    @Provides
    fun provideMessageDao(db: KmailDatabase): MessageDao = db.messageDao()

    @Provides
    fun provideCredentialDao(db: KmailDatabase): CredentialDao = db.credentialDao()

}
