package com.avatarping.vpn.di

import android.content.Context
import androidx.room.Room
import com.avatarping.data.crypto.AndroidKeystoreCipher
import com.avatarping.data.crypto.PayloadCipher
import com.avatarping.data.db.AppDatabase
import com.avatarping.data.prefs.SettingsDataStore
import com.avatarping.data.repository.LogRepositoryImpl
import com.avatarping.data.repository.ServerRepositoryImpl
import com.avatarping.data.repository.SubscriptionRepositoryImpl
import com.avatarping.data.repository.TrafficRepositoryImpl
import com.avatarping.domain.repository.LogRepository
import com.avatarping.domain.repository.ServerRepository
import com.avatarping.domain.repository.SettingsRepository
import com.avatarping.domain.repository.SubscriptionRepository
import com.avatarping.domain.repository.TrafficRepository
import com.avatarping.xray.XrayBridgeAdapter
import com.avatarping.xray.XrayEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun provideCipher(): PayloadCipher = AndroidKeystoreCipher()

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "avatarping.db").build()

    @Provides
    @Singleton
    fun provideSettingsRepository(@ApplicationContext context: Context): SettingsRepository =
        SettingsDataStore(context)

    @Provides
    @Singleton
    fun provideLogRepository(db: AppDatabase): LogRepository =
        LogRepositoryImpl(db.logDao())

    @Provides
    @Singleton
    fun provideTrafficRepository(db: AppDatabase): TrafficRepository =
        TrafficRepositoryImpl(db.trafficDao())

    @Provides
    @Singleton
    fun provideServerRepository(
        db: AppDatabase,
        cipher: PayloadCipher,
        logRepository: LogRepository
    ): ServerRepository = ServerRepositoryImpl(db.serverDao(), cipher, logRepository)

    @Provides
    @Singleton
    fun provideSubscriptionRepository(
        db: AppDatabase,
        serverRepository: ServerRepository,
        cipher: PayloadCipher,
        logRepository: LogRepository
    ): SubscriptionRepository = SubscriptionRepositoryImpl(
        db.subscriptionDao(), serverRepository, cipher, logRepository
    )

    @Provides
    @Singleton
    fun provideXrayEngine(): XrayEngine = XrayBridgeAdapter()
}
