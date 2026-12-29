package cc.hafa.latr.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface TodoDao {
    @Query("SELECT * FROM todos WHERE deleted = 0 ORDER BY createdAt DESC")
    fun getAllTodos(): Flow<List<Todo>>

    @Query("SELECT * FROM todos WHERE deleted = 0")
    suspend fun getLiveSnapshot(): List<Todo>

    /** Includes tombstones — only the sign-in merge wants those. */
    @Query("SELECT * FROM todos")
    suspend fun getAllSnapshot(): List<Todo>

    @Insert
    suspend fun insert(todo: Todo)

    /** Overwrites rows already there, a restored todo's tombstone among them. */
    @Upsert
    suspend fun upsertAll(todos: List<Todo>)

    @Update
    suspend fun update(todo: Todo)

    @Query("SELECT * FROM todos WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): Todo?

    @Insert
    suspend fun insertAll(todos: List<Todo>)

    @Query("DELETE FROM todos")
    suspend fun deleteAll()

    /** Deletes these rows by id. */
    @Delete
    suspend fun deleteRows(todos: List<Todo>)

    /** Deletes the rows still exactly as in [moved], leaving ones added or changed since. */
    @Transaction
    suspend fun deleteUnchanged(moved: List<Todo>) = deleteRows(unchangedSince(moved, getAllSnapshot()))

    @Transaction
    suspend fun replaceAll(todos: List<Todo>) {
        deleteAll()
        insertAll(todos)
    }
}
