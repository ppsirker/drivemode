package dev.drivemode.techtest.android

import android.app.Application
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import javax.inject.Inject

// ----------- Activity -------------
@AndroidEntryPoint
class MainActivity: ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val vm: OpenLibraryTestViewModel by viewModels()
        vm.search("science") // load sample data

        setContent {
            val books = vm.books.collectAsState()
            MyApplicationTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .padding(innerPadding)
                            .fillMaxWidth()
                    ) {
                        LazyColumn {
                            items(items = books.value, key = { it.key }) {
                                Column(Modifier.padding(8.dp)) {
                                    AsyncImage(
                                        model = it.coverId?.let { id ->
                                            "https://covers.openlibrary.org/b/id/$id-M.jpg"
                                        },
                                        contentDescription = it.title
                                    )
                                    Text(it.title ?: "")
                                    Text(it.authors.firstOrNull()?.name ?: "")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ----------- ViewModel -------------
@HiltViewModel
class OpenLibraryTestViewModel @Inject constructor(
    private val network: OpenLibraryApi
) : ViewModel() {

    private val _books = MutableStateFlow<List<WorkItem>>(emptyList())
    val books = _books.asStateFlow()

    fun search(subject: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                Log.d("OpenLibraryVM", "Searching for $subject")
                val result = network.searchBySubject(subject)
                _books.value = result.works
            } catch (e: Exception) {
                Log.e("OpenLibraryVM", "Error: ${e.message}", e)
            }
        }
    }
}

// ----------- Data classes -------------
data class SubjectResponse(
    val key: String?,
    val name: String?,
    val works: List<WorkItem>
)

data class WorkItem(
    val key: String,
    val title: String?,
    val authors: List<AuthorRef> = emptyList(),
    val coverId: Long?
)

data class AuthorRef(val name: String?)

// ----------- Retrofit API -------------
interface OpenLibraryApi {
    @GET("subjects/{subject}.json")
    suspend fun searchBySubject(
        @Path("subject") subject: String,
        @Query("limit") limit: Int = 20,
        @Query("offset") offset: Int = 0
    ): SubjectResponse

    companion object {
        fun create(): OpenLibraryApi {
            return Retrofit.Builder()
                .baseUrl("https://openlibrary.org/")
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(OpenLibraryApi::class.java)
        }
    }
}

@HiltAndroidApp
class MyApplication:Application()
// ----------- Hilt Module -------------
@Module
@InstallIn(SingletonComponent::class)
class OpenLibraryModule {
    @Provides
    fun provideOpenLibraryApi(): OpenLibraryApi {
        return OpenLibraryApi.create()
    }
}
