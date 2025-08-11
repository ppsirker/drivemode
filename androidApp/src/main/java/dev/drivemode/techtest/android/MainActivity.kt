package dev.drivemode.techtest.android

import android.app.Application
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.Keep
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Room
import androidx.room.RoomDatabase
import coil.compose.AsyncImage
import com.google.gson.annotations.SerializedName
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

@HiltAndroidApp
class MyApplication : Application()

interface OpenLibraryApi {
    @GET("subjects/{subject}.json")
    suspend fun searchBySubject(
        @Path("subject") subject: String,
        @Query("limit") limit: Int = 20,
        @Query("offset") offset: Int = 0
    ): SubjectResponse

    @GET("works/{workId}.json")
    suspend fun getWorkDetails(@Path("workId") workId: String): WorkDetailsResponse

    companion object {
        fun create(): OpenLibraryApi =
            Retrofit.Builder()
                .baseUrl("https://openlibrary.org/")
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(OpenLibraryApi::class.java)
    }
}

@Keep
data class SubjectResponse(
    val key: String? = null,
    val name: String? = null,
    val works: List<WorkItem> = emptyList()
)

@Keep
data class WorkItem(
    val key: String,
    val title: String? = null,
    val authors: List<AuthorRef> = emptyList(),
    @SerializedName("cover_id") val coverId: Long? = null
)

@Keep
data class AuthorRef(val name: String? = null)

@Keep
data class WorkDetailsResponse(
    val key: String? = null,
    val title: String? = null,
    val description: Any? = null,
    @SerializedName("first_publish_date") val firstPublishDate: String? = null,
    val authors: List<Map<String, Any?>>? = null
)

private fun WorkDetailsResponse.descriptionText(): String? =
    when (val d = description) {
        is String -> d
        is Map<*, *> -> (d["value"] as? String)
        else -> null
    }

@Entity(
    tableName = "books",
    indices = [Index(value = ["subject"]), Index(value = ["workKey"], unique = false)]
)
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subject: String,
    val workKey: String,
    val title: String?,
    val authorNames: String,
    val coverId: Long?
)

@Entity(tableName = "work_details")
data class WorkDetailsEntity(
    @PrimaryKey val workKey: String,
    val title: String?,
    val authorNames: String,
    val firstPublishDate: String?,
    val description: String?,
    val coverId: Long?
)

@Entity(tableName = "last_search")
data class LastSearchEntity(
    @PrimaryKey val id: Int = 0,
    val subject: String,
    val timestampMs: Long
)

@Dao
interface BookDao {
    @androidx.room.Query("SELECT * FROM books WHERE subject = :subject ORDER BY title COLLATE NOCASE ASC")
    fun observeBooksBySubject(subject: String): Flow<List<BookEntity>>

    @androidx.room.Query("SELECT * FROM books WHERE subject = :subject ORDER BY title COLLATE NOCASE ASC")
    suspend fun getBooksBySubjectOnce(subject: String): List<BookEntity>

    @androidx.room.Query("DELETE FROM books WHERE subject = :subject")
    suspend fun deleteBySubject(subject: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<BookEntity>)
}

@Dao
interface WorkDetailsDao {
    @androidx.room.Query("SELECT * FROM work_details WHERE workKey = :workKey LIMIT 1")
    fun observeDetails(workKey: String): Flow<WorkDetailsEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(details: WorkDetailsEntity)
}

@Dao
interface LastSearchDao {
    @androidx.room.Query("SELECT * FROM last_search WHERE id = 0")
    suspend fun get(): LastSearchEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: LastSearchEntity)
}

@Database(
    entities = [BookEntity::class, WorkDetailsEntity::class, LastSearchEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDb : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun workDetailsDao(): WorkDetailsDao
    abstract fun lastSearchDao(): LastSearchDao
}

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton
    fun provideApi(): OpenLibraryApi = OpenLibraryApi.create()

    @Provides @Singleton
    fun provideDb(app: Application): AppDb =
        Room.databaseBuilder(app, AppDb::class.java, "techtest.db").build()

    @Provides fun provideBookDao(db: AppDb): BookDao = db.bookDao()
    @Provides fun provideWorkDetailsDao(db: AppDb): WorkDetailsDao = db.workDetailsDao()
    @Provides fun provideLastSearchDao(db: AppDb): LastSearchDao = db.lastSearchDao()

    @Provides fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO
}

@Singleton
class BookRepository @Inject constructor(
    private val api: OpenLibraryApi,
    private val bookDao: BookDao,
    private val detailsDao: WorkDetailsDao,
    private val lastSearchDao: LastSearchDao,
) {

    fun observeBooks(subject: String): Flow<List<BookEntity>> =
        bookDao.observeBooksBySubject(subject)

    fun observeWorkDetails(workKey: String): Flow<WorkDetailsEntity?> =
        detailsDao.observeDetails(workKey)

    suspend fun searchAndCache(subject: String): Result<Unit> = runCatching {
        val network = api.searchBySubject(subject = subject, limit = 50)
        val toInsert = network.works.map {
            BookEntity(
                subject = subject,
                workKey = it.key,
                title = it.title,
                authorNames = it.authors.mapNotNull { a -> a.name }.joinToString(";"),
                coverId = it.coverId
            )
        }
        bookDao.deleteBySubject(subject)
        bookDao.insertAll(toInsert)

        lastSearchDao.upsert(
            LastSearchEntity(
                id = 0,
                subject = subject,
                timestampMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun ensureBooksAvailable(subject: String) {
        val cached = bookDao.getBooksBySubjectOnce(subject)
        if (cached.isEmpty()) {
            searchAndCache(subject)
        } else {
            runCatching { searchAndCache(subject) }
        }
    }

    suspend fun fetchWorkDetails(workKey: String, coverId: Long?, titleHint: String?, authorHint: String?) {
        runCatching {
            val id = workKey.substringAfterLast("/")
            val net = api.getWorkDetails(id)
            val details = WorkDetailsEntity(
                workKey = workKey,
                title = net.title ?: titleHint,
                authorNames = authorHint ?: "",
                firstPublishDate = net.firstPublishDate,
                description = net.descriptionText(),
                coverId = coverId
            )
            detailsDao.upsert(details)
        }.onFailure {
        }
    }

    suspend fun getLastSearch(): LastSearchEntity? = lastSearchDao.get()
}

@Composable
fun MyApplicationTheme(content: @Composable () -> Unit) {
    MaterialTheme(content = content)
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AppRoot() }
    }
}

@Composable
private fun AppRoot() {
    val navController = rememberNavController()
    MyApplicationTheme {
        NavHost(navController = navController, startDestination = "list") {
            composable("list") { ListScreen(
                onOpenDetails = { workKey, title, author, coverId ->
                    navController.navigate(
                        "details?workKey=${workKey}&title=${title.orEmpty()}&author=${author.orEmpty()}&coverId=${coverId ?: -1}"
                    )
                }
            ) }
            composable(
                route = "details?workKey={workKey}&title={title}&author={author}&coverId={coverId}",
                arguments = listOf(
                    navArgument("workKey") { type = NavType.StringType; nullable = false },
                    navArgument("title") { type = NavType.StringType; defaultValue = "" },
                    navArgument("author") { type = NavType.StringType; defaultValue = "" },
                    navArgument("coverId") { type = NavType.LongType; defaultValue = -1L }
                )
            ) { backStackEntry ->
                val title = backStackEntry.arguments?.getString("title")
                val author = backStackEntry.arguments?.getString("author")
                val coverId = backStackEntry.arguments?.getLong("coverId")?.takeIf { it > 0 }
                DetailScreen(titleHint = title, authorHint = author, coverId = coverId)
            }
        }
    }
}

@HiltViewModel
class ListViewModel @Inject constructor(
    private val repo: BookRepository,
    private val io: CoroutineDispatcher
) : ViewModel() {

    private val _subject = MutableStateFlow("")
    val subject: StateFlow<String> = _subject

    @OptIn(ExperimentalCoroutinesApi::class)
    val books: StateFlow<List<BookEntity>> =
        _subject
            .flatMapLatest { sub ->
                if (sub.isBlank()) flowOf(emptyList())
                else repo.observeBooks(sub)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var firstLaunchHandled = false

    fun initAndLoad(context: Context) {
        if (firstLaunchHandled) return
        firstLaunchHandled = true
        viewModelScope.launch(io) {
            val last = repo.getLastSearch()
            val startSubject = last?.subject?.ifBlank { "science" } ?: "science"
            _subject.value = startSubject

            repo.ensureBooksAvailable(startSubject)

            last?.let {
                val ts = formatTimestamp(it.timestampMs)
                launch(Dispatchers.Main) {
                    Toast.makeText(context, "Last search: $ts", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun onSubjectChange(new: String) {
        _subject.value = new.trim()
    }

    fun onSearchClick() {
        val sub = _subject.value.ifBlank { return }
        viewModelScope.launch(io) {
            repo.searchAndCache(sub)
        }
    }

    private fun formatTimestamp(ms: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        sdf.timeZone = TimeZone.getDefault()
        return sdf.format(ms)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListScreen(
    onOpenDetails: (workKey: String, title: String?, author: String?, coverId: Long?) -> Unit,
    vm: ListViewModel = androidx.hilt.navigation.compose.hiltViewModel()
) {
    val context = LocalContext.current
    val subject by vm.subject.collectAsState()
    val books by vm.books.collectAsState()

    LaunchedEffect(Unit) {
        vm.initAndLoad(context)
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("OpenLibrary Books") })
    }) { innerPadding ->
        Column(
            Modifier
                .padding(innerPadding)
                .padding(16.dp)
                .fillMaxSize()
        ) {
            OutlinedTextField(
                value = subject,
                onValueChange = {
                    vm.onSubjectChange(it)
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Search subject, e.g. science, fantasy") },
                singleLine = true
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = { vm.onSearchClick() }) { Text("Search") }
            Spacer(Modifier.height(12.dp))

            if (books.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No results")
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(books, key = { it.id }) { item ->
                        ElevatedCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onOpenDetails(item.workKey, item.title, firstAuthor(item.authorNames), item.coverId)
                                }
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                AsyncImage(
                                    model = item.coverId?.let { "https://covers.openlibrary.org/b/id/${it}-M.jpg" },
                                    contentDescription = item.title,
                                    modifier = Modifier.size(72.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(item.title.orEmpty(), style = MaterialTheme.typography.titleMedium)
                                    Text(firstAuthor(item.authorNames) ?: "Unknown author", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun firstAuthor(joined: String?): String? =
    joined?.split(";")?.firstOrNull()?.takeIf { it.isNotBlank() }

@HiltViewModel
class DetailViewModel @Inject constructor(
    private val repo: BookRepository,
    io: CoroutineDispatcher,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val workKey: String = savedStateHandle["workKey"] ?: ""

    private val _titleHint = MutableStateFlow(savedStateHandle["title"] ?: "")
    private val _authorHint = MutableStateFlow(savedStateHandle["author"] ?: "")
    private val _coverId = MutableStateFlow((savedStateHandle.get<Long>("coverId") ?: -1L).takeIf { it > 0 })

    val details: StateFlow<WorkDetailsEntity?> =
        repo.observeWorkDetails(workKey)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch(io) {
            repo.fetchWorkDetails(
                workKey = workKey,
                coverId = _coverId.value,
                titleHint = _titleHint.value,
                authorHint = _authorHint.value
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailScreen(
    titleHint: String?,
    authorHint: String?,
    coverId: Long?,
    vm: DetailViewModel = androidx.hilt.navigation.compose.hiltViewModel()
) {
    val detail by vm.details.collectAsState()
    Scaffold(topBar = {
        TopAppBar(title = { Text("Book Details") })
    }) { innerPadding ->
        Column(
            Modifier
                .padding(innerPadding)
                .padding(16.dp)
                .fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AsyncImage(
                model = (detail?.coverId ?: coverId)?.let { "https://covers.openlibrary.org/b/id/${it}-L.jpg" },
                contentDescription = detail?.title ?: titleHint,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .height(240.dp)
            )
            Text(detail?.title ?: titleHint.orEmpty(), style = MaterialTheme.typography.headlineSmall)
            Text(firstAuthor(detail?.authorNames) ?: authorHint ?: "Unknown author", style = MaterialTheme.typography.titleMedium)
            Text("First published: ${detail?.firstPublishDate ?: "N/A"}", style = MaterialTheme.typography.bodyMedium)
            Text(detail?.description ?: "No description available.", style = MaterialTheme.typography.bodyMedium)
        }
    }
}
