package org.wit.vitasense.db

import androidx.room.*

@Entity(tableName = "step_days")
data class StepDay(@PrimaryKey val date: String, val steps: Int)

@Entity(tableName = "walks")
data class Walk(
    @PrimaryKey val start: Long, val kind: String, val beforeMood: String,
    val afterMood: String? = null, val elapsed: Long = 0, val steps: Int = 0,
    val meters: Double = 0.0, val finished: Boolean = false,
)

@Entity(tableName = "fixes", primaryKeys = ["walk", "time"],
    foreignKeys = [ForeignKey(entity = Walk::class, parentColumns = ["start"],
        childColumns = ["walk"], onDelete = ForeignKey.CASCADE)])
data class Fix(val walk: Long, val time: Long, val lat: Double, val lon: Double, val segment: Boolean)

@Entity(tableName = "places")
data class Place(@PrimaryKey val cloudId: String, val lat: Double, val lon: Double)

@Entity(tableName = "media", primaryKeys = ["cloudId", "id"])
class Media(val cloudId: String, val id: String, val kind: String, val bytes: ByteArray)

@Entity(tableName = "focus_blocks")
data class FocusBlock(
    @PrimaryKey val start: Long, val task: String, val target: Long,
    val spent: Long = 0, val runningSince: Long? = start, val finished: Boolean = false,
    val pauses: Int = 0, val rating: Int? = null,
) {
    fun elapsed(now: Long) = (spent + (runningSince?.let { now - it } ?: 0)).coerceIn(spent, target)
    fun stop(now: Long, end: Boolean): FocusBlock {
        val time = elapsed(now)
        val done = end || time == target
        return copy(spent = time, runningSince = null, finished = done,
            pauses = pauses + if (!done && runningSince != null) 1 else 0)
    }
}

@Entity(tableName = "screen_nights")
data class ScreenNight(@PrimaryKey val date: String, val bedtime: Long, val minutes: Int)

interface MobileRecords {
    @Upsert suspend fun save(day: StepDay)
    @Query("SELECT * FROM step_days WHERE date >= :start ORDER BY date")
    suspend fun stepDays(start: String): List<StepDay>
    @Insert suspend fun begin(walk: Walk)
    @Update suspend fun update(walk: Walk): Int
    @Insert suspend fun append(fix: Fix)
    @Query("SELECT * FROM walks ORDER BY start DESC") suspend fun walks(): List<Walk>
    @Query("DELETE FROM walks WHERE start=:id") suspend fun deleteWalk(id: Long)
    @Query("SELECT * FROM fixes WHERE walk=:id ORDER BY time") suspend fun route(id: Long): List<Fix>
    @Query("SELECT f.* FROM fixes f JOIN (SELECT walk, MAX(time) AS latest FROM fixes GROUP BY walk) AS ends ON f.walk=ends.walk AND f.time=ends.latest")
    suspend fun endpoints(): List<Fix>

    @Upsert suspend fun save(place: Place)
    @Query("SELECT * FROM places") suspend fun places(): List<Place>
    @Query("DELETE FROM places WHERE cloudId=:key") suspend fun removePlace(key: String)
    @Insert suspend fun attach(media: Media)
    @Query("SELECT * FROM media WHERE cloudId=:key ORDER BY rowid") suspend fun media(key: String): List<Media>
    @Query("DELETE FROM media WHERE cloudId=:key") suspend fun removeMedia(key: String)

    @Query("UPDATE focus_blocks SET spent=target, runningSince=NULL, finished=1 WHERE start=:start AND runningSince=:since AND finished=0")
    suspend fun completeFocus(start: Long, since: Long): Int
    @Upsert suspend fun save(block: FocusBlock)
    @Query("SELECT * FROM focus_blocks ORDER BY start DESC") suspend fun focus(): List<FocusBlock>
    @Query("DELETE FROM focus_blocks WHERE start=:id") suspend fun deleteFocus(id: Long)
    @Upsert suspend fun save(night: ScreenNight)
    @Query("SELECT * FROM screen_nights") suspend fun nightsWithScreen(): List<ScreenNight>
    @Query("DELETE FROM screen_nights") suspend fun clearUsage()
    @Query("DELETE FROM walks") suspend fun clearWalks()
    @Query("DELETE FROM step_days") suspend fun clearSteps()
    @Query("DELETE FROM focus_blocks") suspend fun clearFocus()
    @Query("DELETE FROM places") suspend fun clearPlaces()
    @Query("DELETE FROM media") suspend fun clearMedia()
}
