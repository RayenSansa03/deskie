package com.deskcompanion.core.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.deskcompanion.core.network.OkHttpServerConnection
import com.deskcompanion.core.network.ServerConnection
import com.deskcompanion.focus.ConnectionStatsRepository
import com.deskcompanion.focus.StatsRepository
import com.deskcompanion.focus.alerts.AlertCenter
import com.deskcompanion.pairing.DataStorePairingRepository
import com.deskcompanion.pairing.PairingRepository
import com.deskcompanion.robot.RobotStore
import dagger.Module
import android.os.SystemClock
import com.deskcompanion.coach.CoachController
import com.deskcompanion.coach.CoachStore
import com.deskcompanion.coach.ConnectionPcNotifier
import com.deskcompanion.coach.pipeline.FrameSource
import com.deskcompanion.coach.pipeline.LandmarkerPipeline
import com.deskcompanion.focus.alerts.AlertSink
import com.deskcompanion.coach.PcNotifier
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class IoDispatcher
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class ApplicationScope
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class PairingStore
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class CoachPrefs
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class RobotPrefs

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @IoDispatcher
    fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides @Singleton @ApplicationScope
    fun applicationScope(@IoDispatcher io: CoroutineDispatcher): CoroutineScope = CoroutineScope(SupervisorJob() + io)

    @Provides @Singleton
    fun okHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS) // keeps the WebSocket alive and detects a dead PC
        .build()

    // One DataStore instance per file, held at app scope.
    @Provides @Singleton @PairingStore
    fun pairingDataStore(@ApplicationContext context: Context, @ApplicationScope scope: CoroutineScope): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = scope) { File(context.filesDir, "datastore/pairing.preferences_pb") }

    @Provides @Singleton
    fun pairingRepository(
        @PairingStore dataStore: DataStore<Preferences>,
        client: OkHttpClient,
        @IoDispatcher io: CoroutineDispatcher,
    ): PairingRepository = DataStorePairingRepository(dataStore, client, io)

    @Provides @Singleton
    fun serverConnection(
        @ApplicationContext context: Context,
        client: OkHttpClient,
        @ApplicationScope scope: CoroutineScope,
    ): ServerConnection {
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
        return OkHttpServerConnection(client, scope, version)
    }

    @Provides @Singleton
    fun statsRepository(connection: ServerConnection, @ApplicationScope scope: CoroutineScope): StatsRepository =
        ConnectionStatsRepository(connection, scope).also { it.start() }

    @Provides @Singleton
    fun alertCenter(stats: StatsRepository, @ApplicationScope scope: CoroutineScope): AlertCenter =
        AlertCenter(stats, scope).also { it.start() }

    @Provides @Singleton
    fun pcNotifier(connection: ServerConnection): PcNotifier = ConnectionPcNotifier(connection)

    @Provides @Singleton @CoachPrefs
    fun coachDataStore(@ApplicationContext context: Context, @ApplicationScope scope: CoroutineScope): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = scope) { File(context.filesDir, "datastore/coach.preferences_pb") }

    @Provides @Singleton
    fun coachStore(@CoachPrefs dataStore: DataStore<Preferences>): CoachStore = CoachStore(dataStore)

    @Provides @Singleton @RobotPrefs
    fun robotDataStore(@ApplicationContext context: Context, @ApplicationScope scope: CoroutineScope): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = scope) { File(context.filesDir, "datastore/robot.preferences_pb") }

    @Provides @Singleton
    fun robotStore(@RobotPrefs dataStore: DataStore<Preferences>): RobotStore = RobotStore(dataStore)

    @Provides @Singleton
    fun alertSink(center: AlertCenter): AlertSink = center

    @Provides @Singleton
    fun frameSource(@ApplicationContext context: Context): FrameSource = LandmarkerPipeline(context)

    @Provides @Singleton
    fun coachController(
        source: FrameSource,
        store: CoachStore,
        alerts: AlertSink,
        pcNotifier: PcNotifier,
        @ApplicationScope scope: CoroutineScope,
    ): CoachController = CoachController(source, store, alerts, pcNotifier, scope) { SystemClock.uptimeMillis() }.also { it.start() }
}
