package rs.rupometar.app.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import rs.rupometar.core.HitKind
import rs.rupometar.core.LatLon
import rs.rupometar.core.Points
import rs.rupometar.core.RideStats
import rs.rupometar.core.VehicleType

@Entity(tableName = "vehicles")
data class Vehicle(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: VehicleType,
    /** Multiplies its measurements, see core Calibration. */
    val gain: Double,
    /** The car's Bluetooth: when it connects, the app offers to start. */
    val bluetooth: String? = null,
    val bluetoothName: String? = null,
)

enum class RideStatus { RECORDING, DONE, INTERRUPTED }

@Entity(tableName = "rides", indices = [Index("startMs"), Index("vehicleId")])
data class Ride(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val type: VehicleType,
    val startMs: Long,
    val endMs: Long,
    val status: RideStatus,
    /** Roughness is -1 when nothing was graded: SQLite has no NaN. */
    @Embedded val stats: RideStats = RideStats(roughness = -1.0),
    @Embedded(prefix = "pt_") val points: Points = Points(0, 0, 0, 0),
    val newPieces: Int = 0,
    /** File name of the raw recording, null when it was not kept. */
    val raw: String? = null,
)

@Entity(tableName = "track", indices = [Index("rideId")], foreignKeys = [ForeignKey(Ride::class, ["id"], ["rideId"], onDelete = ForeignKey.CASCADE)])
data class Track(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rideId: Long, val timeMs: Long, val lat: Double, val lon: Double, val altitude: Double?, val speed: Double, val lean: Double,
)

@Entity(
    tableName = "pieces", indices = [Index("rideId"), Index("cell"), Index("street"), Index("timeMs")],
    foreignKeys = [ForeignKey(Ride::class, ["id"], ["rideId"], onDelete = ForeignKey.CASCADE)],
)
data class Piece(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rideId: Long,
    val timeMs: Long,
    /** Encoded polyline. */
    val path: String,
    val lat: Double, val lon: Double, val bearing: Double,
    val lengthM: Double, val speed: Double, val roughness: Double,
    val cell: Long,
    val street: String? = null,
    val place: String? = null,
    /** The map was already asked for the street. */
    val named: Boolean = false,
) { val mid get() = LatLon(lat, lon) }

@Entity(
    tableName = "hits", indices = [Index("rideId"), Index("holeId")],
    foreignKeys = [ForeignKey(Ride::class, ["id"], ["rideId"], onDelete = ForeignKey.CASCADE)],
)
data class HitRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rideId: Long, val holeId: Long? = null, val timeMs: Long, val lat: Double, val lon: Double, val bearing: Double,
    val kind: HitKind, val peakG: Double, val severity: Double, val speed: Double,
)

/** A hole, a bump or a speed bump in the Rupodex. */
@Entity(tableName = "holes")
data class Hole(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val lat: Double, val lon: Double, val bearing: Double, val kind: HitKind,
    val firstMs: Long, val lastMs: Long, val hits: Int,
    /** The hardest hit, corrected for speed and vehicle. */
    val severity: Double, val peakG: Double,
    /** How many times in a row it was driven past without a hit. */
    val misses: Int = 0,
    val street: String? = null, val place: String? = null,
    /** Somebody said what this is, so no later ride changes it. */
    @ColumnInfo(defaultValue = "0") val marked: Boolean = false,
) { val pos get() = LatLon(lat, lon) }

@Entity(tableName = "missions", primaryKeys = ["week", "mission"])
data class MissionDone(val week: Long, val mission: String, val reward: Int, val timeMs: Long)

@Entity(tableName = "shared_maps")
data class ImportedMap(@PrimaryKey val id: String, val name: String, val timeMs: Long, val json: String)

data class RoadRow(val path: String, val cell: Long, val roughness: Double)
data class CellRow(val cell: Long, val roughness: Double)
data class StreetRow(val street: String, val place: String?, val roughness: Double, val lengthM: Double, val rides: Int, val lastMs: Long)
data class MonthRow(val month: String, val roughness: Double, val lengthM: Double)
data class SharedRow(val cell: Long, val roughness: Double, val rides: Int, val street: String?, val place: String?)
data class EndRow(val lat: Double, val lon: Double)
data class Totals(val rides: Int, val distanceM: Double, val movingS: Double, val points: Int, val potholes: Int)

private const val DONE = "rides.status != 'RECORDING'"
/** Mean of squares weighted by length, corrected for the vehicle, as the engine does it. */
private const val MEAN = "SUM(pieces.roughness * pieces.roughness * vehicles.gain * vehicles.gain * pieces.lengthM) / SUM(pieces.lengthM)"
private const val JOIN = "FROM pieces JOIN rides ON rides.id = pieces.rideId JOIN vehicles ON vehicles.id = rides.vehicleId"

/** Queries named ...Sq return the square of the roughness, because old Android has no SQRT. */
@Dao
interface RideDao {
    @Query("SELECT * FROM vehicles ORDER BY id") fun vehicles(): Flow<List<Vehicle>>
    @Query("SELECT * FROM vehicles ORDER BY id") suspend fun vehicleList(): List<Vehicle>
    @Query("SELECT * FROM vehicles WHERE id = :id") suspend fun vehicle(id: Long): Vehicle?
    @Query("SELECT * FROM vehicles WHERE bluetooth = :address LIMIT 1") suspend fun vehicleByBluetooth(address: String): Vehicle?
    @Insert suspend fun add(v: Vehicle): Long
    @Update suspend fun update(v: Vehicle)
    @Query("DELETE FROM vehicles WHERE id = :id") suspend fun deleteVehicle(id: Long)
    @Query("SELECT COUNT(*) FROM rides WHERE vehicleId = :id") suspend fun ridesOf(id: Long): Int

    @Insert suspend fun add(r: Ride): Long
    @Update suspend fun update(r: Ride)
    @Query("SELECT * FROM rides WHERE id = :id") suspend fun ride(id: Long): Ride?
    @Query("SELECT * FROM rides WHERE id = :id") fun rideFlow(id: Long): Flow<Ride?>
    @Query("SELECT * FROM rides WHERE $DONE ORDER BY startMs DESC") fun rides(): Flow<List<Ride>>
    @Query("SELECT * FROM rides WHERE $DONE ORDER BY startMs") suspend fun rideList(): List<Ride>
    @Query("SELECT * FROM rides WHERE status = 'RECORDING'") suspend fun unfinished(): List<Ride>
    @Query("DELETE FROM rides WHERE id = :id") suspend fun deleteRide(id: Long)
    @Query("SELECT COUNT(*) AS rides, COALESCE(SUM(distanceM), 0) AS distanceM, COALESCE(SUM(movingS), 0) AS movingS, COALESCE(SUM(pt_newRoad + pt_distance + pt_coffee + pt_handsOff + pt_missions), 0) AS points, COALESCE(SUM(potholes), 0) AS potholes FROM rides WHERE $DONE")
    fun totals(): Flow<Totals>

    @Insert suspend fun addTrack(t: List<Track>)
    @Insert suspend fun addPieces(p: List<Piece>)
    @Insert suspend fun addHits(h: List<HitRow>)
    @Query("SELECT * FROM track WHERE rideId = :ride ORDER BY timeMs") suspend fun track(ride: Long): List<Track>
    @Query("SELECT * FROM pieces WHERE rideId = :ride ORDER BY timeMs") suspend fun pieces(ride: Long): List<Piece>
    @Query("SELECT * FROM pieces WHERE rideId = :ride ORDER BY timeMs") fun piecesFlow(ride: Long): Flow<List<Piece>>
    @Query("SELECT * FROM pieces WHERE timeMs < :before") suspend fun piecesBefore(before: Long): List<Piece>
    @Query("SELECT * FROM hits WHERE rideId = :ride ORDER BY timeMs") suspend fun hits(ride: Long): List<HitRow>
    @Query("SELECT * FROM hits WHERE holeId = :hole ORDER BY timeMs DESC") fun hitsOfHole(hole: Long): Flow<List<HitRow>>
    @Query("UPDATE hits SET holeId = :hole WHERE id = :hit") suspend fun link(hit: Long, hole: Long)
    @Query("DELETE FROM track WHERE rideId = :ride") suspend fun clearTrack(ride: Long)
    @Query("DELETE FROM pieces WHERE rideId = :ride") suspend fun clearPieces(ride: Long)
    @Query("DELETE FROM hits WHERE rideId = :ride") suspend fun clearHits(ride: Long)

    @Query("SELECT * FROM pieces WHERE named = 0 LIMIT :limit") suspend fun unnamed(limit: Int): List<Piece>
    @Query("SELECT COUNT(*) FROM pieces WHERE named = 0") suspend fun unnamedCount(): Int
    @Query("UPDATE pieces SET street = :street, place = :place, named = 1 WHERE id = :id") suspend fun name(id: Long, street: String?, place: String?)

    @Query("SELECT * FROM holes ORDER BY severity DESC") fun holes(): Flow<List<Hole>>
    @Query("SELECT * FROM holes") suspend fun holeList(): List<Hole>
    @Query("SELECT * FROM holes WHERE id = :id") fun hole(id: Long): Flow<Hole?>
    @Insert suspend fun add(h: Hole): Long
    @Insert suspend fun addHoles(h: List<Hole>)
    @Update suspend fun update(h: Hole)
    @Query("DELETE FROM holes") suspend fun clearHoles()
    @Query("UPDATE holes SET street = :street, place = :place WHERE id = :id") suspend fun nameHole(id: Long, street: String?, place: String?)

    /** Newest last, so that it is drawn on top. */
    @Query("SELECT pieces.path AS path, pieces.cell AS cell, pieces.roughness * vehicles.gain AS roughness $JOIN WHERE $DONE ORDER BY pieces.timeMs") fun roads(): Flow<List<RoadRow>>
    @Query("SELECT pieces.cell AS cell, $MEAN AS roughness $JOIN WHERE $DONE AND vehicles.id = :vehicle GROUP BY pieces.cell") suspend fun cellsOfSq(vehicle: Long): List<CellRow>
    @Query("SELECT pieces.cell AS cell, $MEAN AS roughness $JOIN WHERE $DONE AND vehicles.id != :vehicle GROUP BY pieces.cell") suspend fun cellsOfOthersSq(vehicle: Long): List<CellRow>
    @Query("SELECT pieces.cell AS cell, $MEAN AS roughness, COUNT(DISTINCT rides.id) AS rides, MAX(pieces.street) AS street, MAX(pieces.place) AS place $JOIN WHERE $DONE GROUP BY pieces.cell") suspend fun sharedCellsSq(): List<SharedRow>
    @Query("SELECT pieces.street AS street, pieces.place AS place, $MEAN AS roughness, SUM(pieces.lengthM) AS lengthM, COUNT(DISTINCT rides.id) AS rides, MAX(pieces.timeMs) AS lastMs $JOIN WHERE $DONE AND pieces.street IS NOT NULL GROUP BY pieces.street, pieces.place HAVING SUM(pieces.lengthM) >= 100")
    fun streetsSq(): Flow<List<StreetRow>>
    @Query("SELECT strftime('%Y-%m', pieces.timeMs / 1000, 'unixepoch', 'localtime') AS month, $MEAN AS roughness, SUM(pieces.lengthM) AS lengthM $JOIN WHERE $DONE AND pieces.street = :street AND pieces.place IS :place GROUP BY month ORDER BY month")
    fun monthsSq(street: String, place: String?): Flow<List<MonthRow>>
    @Query("SELECT pieces.path AS path, pieces.cell AS cell, pieces.roughness * vehicles.gain AS roughness $JOIN WHERE $DONE AND pieces.street = :street AND pieces.place IS :place ORDER BY pieces.timeMs") fun roadsOfStreet(street: String, place: String?): Flow<List<RoadRow>>

    @Query("SELECT COUNT(*) FROM (SELECT MIN(timeMs) AS first FROM pieces WHERE street IS NOT NULL GROUP BY street, place) WHERE first >= :from AND first < :to") suspend fun newStreets(from: Long, to: Long): Int
    @Query("SELECT COUNT(DISTINCT s.cell) FROM pieces s WHERE s.timeMs >= :from AND s.timeMs < :to AND (SELECT MAX(o.timeMs) FROM pieces o WHERE o.cell = s.cell AND o.timeMs < :from) < :old") suspend fun remeasured(from: Long, to: Long, old: Long): Int
    @Query("SELECT COUNT(*) FROM (SELECT MAX(timeMs) AS last FROM pieces GROUP BY cell) WHERE last < :old") suspend fun oldCells(old: Long): Int
    @Query("SELECT * FROM rides WHERE $DONE AND startMs >= :from AND startMs < :to") suspend fun ridesBetween(from: Long, to: Long): List<Ride>

    @Query("SELECT lat, lon FROM track WHERE id IN (SELECT MIN(id) FROM track GROUP BY rideId UNION SELECT MAX(id) FROM track GROUP BY rideId)") suspend fun ends(): List<EndRow>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun add(m: MissionDone): Long
    @Query("SELECT * FROM missions") fun missions(): Flow<List<MissionDone>>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun add(m: ImportedMap)
    @Query("SELECT * FROM shared_maps ORDER BY timeMs DESC") fun sharedMaps(): Flow<List<ImportedMap>>
    @Query("DELETE FROM shared_maps WHERE id = :id") suspend fun deleteSharedMap(id: String)
}

@Database(
    entities = [Vehicle::class, Ride::class, Track::class, Piece::class, HitRow::class, Hole::class, MissionDone::class, ImportedMap::class],
    version = 2,
)
abstract class Db : RoomDatabase() {
    abstract fun rides(): RideDao

    companion object {
        fun open(context: Context): Db = Room.databaseBuilder(context, Db::class.java, "rupometar.db").addMigrations(MARKED).build()

        val MARKED = object : Migration(1, 2) { override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("ALTER TABLE holes ADD COLUMN marked INTEGER NOT NULL DEFAULT 0") }
    }
}
