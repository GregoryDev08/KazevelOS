package com.kazevel.air.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class GarageCarItem(
    val id: String,
    val name: String,
    val brand: String,
    val category: String
)

/**
 * Repositorio de "Mi Garaje" para Kazevel Air:
 * - Incluye los 15 modelos del catálogo Ecuador (descargados bajo demanda y cacheados en disco).
 * - Incluye la foto propia del usuario ("custom"), guardada localmente redimensionada (máx 720 px).
 */
object GarageRepository {
    private const val BASE_URL = "https://kazevel.vercel.app/garage/cars/"
    const val CUSTOM_CAR_ID = "custom"

    val catalog: List<GarageCarItem> = listOf(
        GarageCarItem("kazevel_default", "Kazevel Concept", "Kazevel", "Sedán"),
        GarageCarItem("chevrolet_sail", "Chevrolet Sail", "Chevrolet", "Sedán"),
        GarageCarItem("kia_picanto", "Kia Picanto", "Kia", "Hatch"),
        GarageCarItem("chevrolet_corsa", "Chevrolet Corsa Evolution", "Chevrolet", "Sedán"),
        GarageCarItem("toyota_hilux", "Toyota Hilux 4×4", "Toyota", "4×4"),
        GarageCarItem("chevrolet_aveo", "Chevrolet Aveo Family", "Chevrolet", "Sedán"),
        GarageCarItem("chevrolet_spark_gt", "Chevrolet Spark GT", "Chevrolet", "Hatch"),
        GarageCarItem("hyundai_grand_i10", "Hyundai Grand i10", "Hyundai", "Hatch"),
        GarageCarItem("kia_rio", "Kia Rio / Soluto", "Kia", "Sedán"),
        GarageCarItem("suzuki_swift", "Suzuki Swift Sport", "Suzuki", "Hatch"),
        GarageCarItem("kia_sportage", "Kia Sportage", "Kia", "SUV"),
        GarageCarItem("hyundai_tucson", "Hyundai Tucson", "Hyundai", "SUV"),
        GarageCarItem("suzuki_grand_vitara", "Grand Vitara SZ", "Suzuki", "SUV"),
        GarageCarItem("chevrolet_dmax", "Chevrolet D-Max 4×4", "Chevrolet", "4×4"),
        GarageCarItem("honda_civic", "Honda Civic Tuning", "Honda", "Tuning")
    )

    private fun cacheDir(context: Context): File =
        File(context.filesDir, "garage_cache").apply { if (!exists()) mkdirs() }

    private fun customPhotoFile(context: Context): File =
        File(cacheDir(context), "custom_car.jpg")

    fun hasCustomCarPhoto(context: Context): Boolean = customPhotoFile(context).exists()

    fun findModel(carId: String): GarageCarItem =
        catalog.firstOrNull { it.id == carId } ?: catalog.first()

    suspend fun loadCarBitmap(context: Context, carId: String): Bitmap? = withContext(Dispatchers.IO) {
        if (carId == CUSTOM_CAR_ID) {
            val f = customPhotoFile(context)
            return@withContext if (f.exists()) runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull() else null
        }
        val cleanId = carId.trim().lowercase().ifBlank { "kazevel_default" }
        val local = File(cacheDir(context), "$cleanId.webp")
        if (local.exists() && local.length() > 500L) {
            return@withContext runCatching { BitmapFactory.decodeFile(local.absolutePath) }.getOrNull()
        }
        runCatching {
            val conn = (URL("$BASE_URL$cleanId.webp").openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 10_000
                instanceFollowRedirects = true
            }
            if (conn.responseCode == 200) {
                val bytes = conn.inputStream.use { it.readBytes() }
                conn.disconnect()
                if (bytes.size > 500) {
                    local.writeBytes(bytes)
                    return@runCatching BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
            } else {
                conn.disconnect()
            }
            null
        }.getOrNull()
    }

    suspend fun saveCustomCarPhoto(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it)
            } ?: return@runCatching false

            val maxW = 720
            val scaled = if (raw.width > maxW) {
                val newH = ((raw.height.toFloat() / raw.width.toFloat()) * maxW).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(raw, maxW, newH, true).also {
                    if (it !== raw) raw.recycle()
                }
            } else {
                raw
            }
            FileOutputStream(customPhotoFile(context)).use { fos ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 88, fos)
            }
            scaled.recycle()
            true
        }.getOrDefault(false)
    }
}
