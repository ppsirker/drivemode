package dev.drivemode.techtest.android.viewmodel

import dev.drivemode.techtest.DetailModel
import dev.drivemode.techtest.Works

class SearchViewModel {
    suspend fun searchBySubject(token: String): Works {
        TODO("Implement searchBySubject")
    }
}
class DetailViewModel {
    suspend fun getDetails(key: String): DetailModel {
        TODO("Implement getDetails")
    }
}
data class Works(
    val books: List<BookModel>,
    val timeStamp: String,
)

data class BookModel(
    val title: String,
    val author: String,
    val key: String,
    val imageUrl: String = "",
)

data class DetailModel(
    
    val book: BookModel,
    val description: String = "",
    val publishDate: String = "",
) {
    companion object {
        val EMPTY = DetailModel(BookModel("", "", "", ""), "", "")
    }
}


