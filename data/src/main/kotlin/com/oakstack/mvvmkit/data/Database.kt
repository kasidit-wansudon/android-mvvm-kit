package com.oakstack.mvvmkit.data

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.RoomDatabase
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "users", indices = [Index("uuid", unique = true), Index("email", unique = true)])
internal data class UserRow(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val uuid: String,
    val name: String,
    val email: String,
    @ColumnInfo(defaultValue = "'user'") val role: String,
    @ColumnInfo("created_at") val createdAt: Long,
)

/** Both tokens are encrypted, see [Vault]. An id is never used twice, so it tells one sign-in from the next. */
@Entity(
    tableName = "sessions",
    indices = [Index("user_id")],
    foreignKeys = [ForeignKey(UserRow::class, ["id"], ["user_id"], onDelete = ForeignKey.CASCADE)],
)
internal class SessionRow(
    @PrimaryKey(autoGenerate = true) val id: Long,
    @ColumnInfo("user_id") val userId: Long,
    @ColumnInfo("access_token") val accessToken: ByteArray,
    @ColumnInfo("refresh_token") val refreshToken: ByteArray,
    @ColumnInfo("expires_at") val expiresAt: Long,
)

@Dao
internal abstract class SessionDao {
    @Query("SELECT * FROM sessions")
    abstract suspend fun session(): SessionRow?

    @Query("SELECT id FROM sessions")
    abstract fun sessionId(): Flow<Long?>

    @Query("SELECT u.* FROM users u JOIN sessions s ON s.user_id = u.id")
    abstract fun user(): Flow<UserRow?>

    /** Only one user is signed in. Whatever is left of another one goes away. */
    @Transaction
    open suspend fun begin(user: UserRow, session: (userId: Long) -> SessionRow) {
        deleteUsers()
        insert(session(insert(user)))
    }

    /**
     * Belongs to an answer from the server, which can arrive after the user has signed out or somebody else
     * has signed in. Then it changes nothing and returns 0.
     */
    @Query("UPDATE sessions SET access_token = :accessToken, refresh_token = :refreshToken, expires_at = :expiresAt WHERE id = :id")
    abstract suspend fun renew(id: Long, accessToken: ByteArray, refreshToken: ByteArray, expiresAt: Long): Int

    /** See [renew]. */
    @Query("UPDATE users SET name = :name, email = :email, role = :role WHERE id = (SELECT user_id FROM sessions WHERE id = :sessionId)")
    abstract suspend fun updateUser(sessionId: Long, name: String, email: String, role: String): Int

    /** The session goes with the user. */
    @Query("DELETE FROM users WHERE id = (SELECT user_id FROM sessions WHERE id = :sessionId)")
    abstract suspend fun end(sessionId: Long): Int

    @Query("DELETE FROM users")
    abstract suspend fun deleteUsers()

    @Insert protected abstract suspend fun insert(user: UserRow): Long
    @Insert protected abstract suspend fun insert(session: SessionRow)
}

@Database(entities = [UserRow::class, SessionRow::class], version = 1)
internal abstract class AppDatabase : RoomDatabase() {
    abstract fun sessions(): SessionDao
}
