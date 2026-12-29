package rs.rupometar.core

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.roundToInt

/**
 * Raw sensors and GPS of a ride in a small file (about 5 MB per hour), so that a better algorithm can be tried on old rides.
 * gzip( "RUPO" version:u8 vehicle:utf then records: type:u8 dtMicros:i32 payload ).
 */
class RawRideWriter(out: OutputStream, type: VehicleType) : RideInput, Closeable {
    private class Gzip(out: OutputStream) : GZIPOutputStream(out, 8192, true) { init { def.setLevel(Deflater.BEST_SPEED) } }

    private val data = DataOutputStream(BufferedOutputStream(Gzip(out), 16384))
    private var last = 0L

    init { data.write(MAGIC); data.writeByte(VERSION); data.writeUTF(type.name) }

    private fun head(kind: Int, tNs: Long) {
        // The first record carries the start, the others the difference
        if (last == 0L) { data.writeByte(START); data.writeLong(tNs); last = tNs }
        val micros = ((tNs - last) / 1000).coerceIn(-Int.MAX_VALUE.toLong(), Int.MAX_VALUE.toLong())
        data.writeByte(kind); data.writeInt(micros.toInt())
        last += micros * 1000
    }

    private fun vector(kind: Int, tNs: Long, x: Double, y: Double, z: Double, scale: Double) {
        head(kind, tNs); data.writeShort(small(x * scale)); data.writeShort(small(y * scale)); data.writeShort(small(z * scale))
    }

    private fun small(v: Double) = if (v.isNaN()) 0 else v.roundToInt().coerceIn(-32767, 32767)

    override fun onAccel(tNs: Long, x: Double, y: Double, z: Double) = vector(ACCEL, tNs, x, y, z, ACCEL_SCALE)
    override fun onGyro(tNs: Long, x: Double, y: Double, z: Double) = vector(GYRO, tNs, x, y, z, GYRO_SCALE)
    override fun onFix(fix: Fix) {
        head(FIX, fix.tNs)
        data.writeDouble(fix.lat); data.writeDouble(fix.lon)
        data.writeFloat(fix.speed.toFloat()); data.writeFloat(fix.accuracy.toFloat()); data.writeFloat(fix.altitude.toFloat())
    }
    override fun onPressure(tNs: Long, hPa: Double) { head(PRESSURE, tNs); data.writeFloat(hPa.toFloat()) }
    override fun onTouch(tNs: Long) = head(TOUCH, tNs)

    /** After this the file is readable up to here even if the phone dies. */
    fun flush() = data.flush()
    override fun close() = data.close()

    companion object {
        internal val MAGIC = "RUPO".toByteArray()
        internal const val VERSION = 1
        internal const val START = 0
        internal const val ACCEL = 1
        internal const val GYRO = 2
        internal const val FIX = 3
        internal const val PRESSURE = 4
        internal const val TOUCH = 5
        internal const val ACCEL_SCALE = 400.0
        internal const val GYRO_SCALE = 900.0

        /** What the ride was recorded in, without reading the rest. */
        fun vehicle(input: InputStream): VehicleType = open(input).second

        private fun open(input: InputStream): Pair<DataInputStream, VehicleType> {
            val d = DataInputStream(BufferedInputStream(GZIPInputStream(input), 16384))
            val magic = ByteArray(4); d.readFully(magic)
            if (!magic.contentEquals(MAGIC) || d.readUnsignedByte() != VERSION) throw IOException("Not a raw ride")
            val name = d.readUTF()
            return d to (VehicleType.entries.find { it.name == name } ?: throw IOException("Unknown vehicle $name"))
        }

        /** Plays the file into [out]. A file cut off in the middle plays up to the cut. Returns the number of records. */
        fun play(input: InputStream, out: RideInput): Int {
            val d = open(input).first
            var t = 0L; var n = 0
            try {
                while (true) {
                    val kind = d.readUnsignedByte()
                    if (kind == START) { t = d.readLong(); continue }
                    t += d.readInt() * 1000L
                    when (kind) {
                        ACCEL -> out.onAccel(t, d.readShort() / ACCEL_SCALE, d.readShort() / ACCEL_SCALE, d.readShort() / ACCEL_SCALE)
                        GYRO -> out.onGyro(t, d.readShort() / GYRO_SCALE, d.readShort() / GYRO_SCALE, d.readShort() / GYRO_SCALE)
                        FIX -> out.onFix(Fix(t, d.readDouble(), d.readDouble(), d.readFloat().toDouble(), d.readFloat().toDouble(), d.readFloat().toDouble()))
                        PRESSURE -> out.onPressure(t, d.readFloat().toDouble())
                        TOUCH -> out.onTouch(t)
                        else -> throw IOException("Unknown record $kind")
                    }
                    n++
                }
            } catch (_: EOFException) {
                // The end, or the place where the phone died
            }
            return n
        }
    }
}
