package com.ethiopiyano.research

import android.app.Application
import com.ethiopiyano.research.data.local.EthiopiyanoDatabase
import com.ethiopiyano.research.data.local.FileStorageManager
import com.ethiopiyano.research.data.local.PreferencesManager
import com.ethiopiyano.research.data.remote.SupabaseClient
import com.ethiopiyano.research.data.repository.ResearchRepository
import com.ethiopiyano.research.export.BackupManager
import com.ethiopiyano.research.export.PdfExporter
import com.ethiopiyano.research.sync.SyncScheduler

class AppContainer(application: Application) {
    val database: EthiopiyanoDatabase = EthiopiyanoDatabase.build(application)
    val fileStorage: FileStorageManager = FileStorageManager(application)
    val preferences: PreferencesManager = PreferencesManager(application)
    val supabaseClient: SupabaseClient = SupabaseClient()
    val repository: ResearchRepository = ResearchRepository(
        db = database,
        fileStorage = fileStorage,
        prefs = preferences,
        supabase = supabaseClient
    )
    val pdfExporter: PdfExporter = PdfExporter(fileStorage)
    val backupManager: BackupManager = BackupManager(application, database, fileStorage)
}

class EthiopiyanoApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        SyncScheduler.schedulePeriodic(this)
    }
}
