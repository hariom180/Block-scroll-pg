package com.secondmind.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import okhttp3.OkHttpClient
import com.secondmind.app.data.art.ArtService
import com.secondmind.app.data.local.AppDatabase
import com.secondmind.app.data.local.AppPreferences
import com.secondmind.app.data.media.AudioFetcher
import com.secondmind.app.data.media.PlaylistDownloader
import com.secondmind.app.data.media.PlaylistJobs
import com.secondmind.app.data.media.YtDlpAudioFetcher
import com.secondmind.app.data.media.YtDlpPlaylist
import com.secondmind.app.data.remote.BackupAiClient
import com.secondmind.app.data.remote.GeminiResearchClient
import com.secondmind.app.data.remote.GitHubClient
import com.secondmind.app.data.remote.HttpPageProbe
import com.secondmind.app.data.remote.ImdbClient
import com.secondmind.app.data.remote.ItunesClient
import com.secondmind.app.data.remote.PlayStoreClient
import com.secondmind.app.data.remote.YouTubeClient
import com.secondmind.app.data.remote.TavilyClient
import com.secondmind.app.data.remote.WikipediaClient
import com.secondmind.app.data.movies.PosterService
import com.secondmind.app.data.search.LinkFinder
import com.secondmind.app.data.search.AiSearchEngine
import com.secondmind.app.data.search.SearchImprover
import com.secondmind.app.data.repository.VaultRepository
import com.secondmind.app.data.screenshot.ScreenshotWatcher

class AppContainer(app: Application) {
    val database: AppDatabase = AppDatabase.getInstance(app)
    val preferences: AppPreferences = AppPreferences(app)
    val geminiClient: GeminiResearchClient = GeminiResearchClient(
        onLog = preferences::addAiLog,
        onUsage = preferences::recordUsage,
        searchBlocked = preferences::isSearchBlocked
    )
    val audioFetcher: AudioFetcher = YtDlpAudioFetcher(app, onLog = preferences::addAiLog)
    val playlists: PlaylistDownloader = YtDlpPlaylist(app, onLog = preferences::addAiLog)
    val playlistJobs: PlaylistJobs = PlaylistJobs()
    val tavily: TavilyClient = TavilyClient(onLog = preferences::addAiLog)
    val backupAi: BackupAiClient = BackupAiClient(
        settings = { preferences.settings.value },
        onLog = preferences::addAiLog
    )
    val github: GitHubClient = GitHubClient(onLog = preferences::addAiLog)
    private val itunes = ItunesClient()
    val posters: PosterService = PosterService(WikipediaClient(), preferences, imdb = ImdbClient(), itunes = itunes)
    val art: ArtService = ArtService(itunes, YouTubeClient(), PlayStoreClient(), preferences)
    val linkFinder: LinkFinder = LinkFinder(
        tavily,
        github = github,
        movies = posters,
        probe = HttpPageProbe(),
        songs = art
    ) { preferences.settings.value }
    val aiSearch: AiSearchEngine = AiSearchEngine(
        client = geminiClient,
        settings = { preferences.settings.value },
        asksToday = { preferences.usage.value.asksToday() },
        backup = backupAi
    )
    val searchImprover: SearchImprover = SearchImprover(
        client = geminiClient,
        dao = database.vaultDao(),
        settings = { preferences.settings.value },
        backup = backupAi
    )
    val repository: VaultRepository = VaultRepository(app, database.vaultDao(), preferences)
}

class SecondMindApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    /** Posters come from Wikimedia, which asks apps to say who they are. */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient {
            OkHttpClient.Builder()
                .addInterceptor { chain ->
                    chain.proceed(chain.request().newBuilder().header("User-Agent", "Snag-Android/1.0 (personal second-memory app)").build())
                }
                .build()
        }
        .crossfade(true)
        .build()

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Wait for the next screenshot again after a restart or an update.
        if (container.preferences.settings.value.screenshotPrompt && ScreenshotWatcher.hasAccess(this)) {
            ScreenshotWatcher.schedule(this)
        }
    }
}
