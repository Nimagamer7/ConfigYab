package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.ProxyConfigEntity
import com.example.data.model.SubscriptionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SubscriptionDao {
    @Query("SELECT * FROM subscriptions ORDER BY isBuiltInFeed ASC, id ASC")
    fun observeAll(): Flow<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions ORDER BY isBuiltInFeed ASC, id ASC")
    suspend fun getAll(): List<SubscriptionEntity>

    @Query("SELECT * FROM subscriptions WHERE isEnabled = 1 ORDER BY id ASC")
    suspend fun getEnabled(): List<SubscriptionEntity>

    @Query("SELECT * FROM subscriptions WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SubscriptionEntity?

    @Query("SELECT COUNT(*) FROM subscriptions")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: SubscriptionEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(entities: List<SubscriptionEntity>)

    @Update
    suspend fun update(entity: SubscriptionEntity)

    @Delete
    suspend fun delete(entity: SubscriptionEntity)

    @Query("UPDATE subscriptions SET isEnabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("SELECT * FROM subscriptions WHERE url = :url LIMIT 1")
    suspend fun findByUrl(url: String): SubscriptionEntity?
}

@Dao
interface ConfigDao {
    @Query("SELECT * FROM proxy_configs ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<ProxyConfigEntity>>

    @Query("SELECT * FROM proxy_configs WHERE isFavorite = 1 ORDER BY CASE WHEN pingMs IS NOT NULL AND pingMs >= 0 THEN pingMs ELSE 999999 END ASC, addedAt DESC")
    fun observeFavorites(): Flow<List<ProxyConfigEntity>>

    @Query("SELECT * FROM proxy_configs")
    suspend fun getAll(): List<ProxyConfigEntity>

    @Query("SELECT * FROM proxy_configs WHERE isFavorite = 1")
    suspend fun getFavorites(): List<ProxyConfigEntity>

    @Query("SELECT fingerprint FROM proxy_configs WHERE subscriptionId = :subId AND isFavorite = 1")
    suspend fun getFavoriteFingerprintsForSub(subId: Long): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(configs: List<ProxyConfigEntity>): List<Long>

    @Query("DELETE FROM proxy_configs WHERE subscriptionId = :subId AND isFavorite = 0")
    suspend fun deleteNonFavoritesBySubscription(subId: Long)

    @Query("DELETE FROM proxy_configs WHERE subscriptionId = :subId")
    suspend fun deleteAllBySubscription(subId: Long)

    @Query("UPDATE proxy_configs SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("UPDATE proxy_configs SET pingMs = :pingMs, pingTestedAt = :testedAt, pingType = :pingType WHERE id = :id")
    suspend fun updatePing(id: Long, pingMs: Int, testedAt: Long, pingType: String)

    @Query("DELETE FROM proxy_configs WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM proxy_configs WHERE pingMs IS NOT NULL AND pingMs < 0 AND isFavorite = 0")
    suspend fun deleteFailedNonFavorites(): Int

    @Query("DELETE FROM proxy_configs WHERE isFavorite = 0")
    suspend fun deleteAllNonFavorites(): Int

    @Query("SELECT COUNT(*) FROM proxy_configs WHERE subscriptionId = :subId")
    suspend fun countForSubscription(subId: Long): Int
}
