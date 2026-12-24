package com.example.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.model.EmailDispatchStatus
import com.example.model.OutboxDispatchItem
import com.example.model.OutboxPhotoEntry
import com.example.model.shouldUseStorageFallback
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

object ExpenseDispatchOutbox {

  private const val TAG = "ExpenseDispatchOutbox"
  private const val OUTBOX_DIR_NAME = "outbox_rendiciones"
  private const val QUEUE_FILE_NAME = "queue.json"
  private const val STORAGE_BUCKET = "gen-lang-client-0744134278.firebasestorage.app"
  private const val XLSX_MIME =
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val queueMutex = Mutex()
  private val lock = Any()

  @Volatile
  private var initialized = false

  data class DispatchServerTelemetry(
    val idRendicion: String,
    val docType: String,
    val advanceStage: String,
    val correoDestino: String,
    val ok: Boolean,
    val httpStatus: Int,
    val resendEmailId: String = "",
    val attachmentMode: String = "",
    val totalDecodedBytes: Long = 0L,
    val endpoint: String = "",
    val error: String = "",
    val timestampMillis: Long = System.currentTimeMillis(),
  )

  private val _items = MutableStateFlow<List<OutboxDispatchItem>>(emptyList())
  val items: StateFlow<List<OutboxDispatchItem>> = _items.asStateFlow()

  private val _telemetry = MutableStateFlow<List<DispatchServerTelemetry>>(emptyList())
  val telemetry: StateFlow<List<DispatchServerTelemetry>> = _telemetry.asStateFlow()

  @Volatile
  private var _simulatedOfflineMode = false
  private val _simulatedOfflineFlow = MutableStateFlow(false)
  val simulatedOfflineMode: StateFlow<Boolean> = _simulatedOfflineFlow.asStateFlow()

  fun setSimulatedOfflineMode(enabled: Boolean) {
    _simulatedOfflineMode = enabled
    _simulatedOfflineFlow.value = enabled
  }

  fun clearTelemetry() {
    _telemetry.value = emptyList()
  }

  private fun recordTelemetry(entry: DispatchServerTelemetry) {
    _telemetry.value = (listOf(entry) + _telemetry.value.filterNot { it.idRendicion == entry.idRendicion }).take(25)
  }

  private val httpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(25, TimeUnit.SECONDS)
      .writeTimeout(60, TimeUnit.SECONDS)
      .readTimeout(60, TimeUnit.SECONDS)
      .build()
  }

  fun outboxRootDir(context: Context): File =
    File(context.filesDir, OUTBOX_DIR_NAME).apply { mkdirs() }

  private fun queueFile(rootDir: File): File = File(rootDir, QUEUE_FILE_NAME)

  fun initialize(context: Context) {
    val appContext = context.applicationContext
    if (initialized) return
    synchronized(lock) {
      if (initialized) return
      val root = outboxRootDir(appContext)
      val loaded = loadQueueFromDisk(root).map { item ->
        if (item.estado == EmailDispatchStatus.ENVIANDO) {
          item.copy(estado = EmailDispatchStatus.EN_COLA, errorMessage = "")
        } else {
          item
        }
      }
      saveQueueToDisk(root, loaded)
      _items.value = loaded
      registerNetworkCallback(appContext)
      initialized = true
    }
  }

  private fun registerNetworkCallback(appContext: Context) {
    runCatching {
      val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return@runCatching
      cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
          scope.launch {
            procesarColaPendiente(appContext)
          }
        }
      })
    }.onFailure { err ->
      Log.w(TAG, "Could not register network callback for outbox", err)
    }
  }

  fun isNetworkOnline(context: Context): Boolean {
    if (_simulatedOfflineMode) return false
    return runCatching {
      val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return false
      val network = cm.activeNetwork ?: return false
      val caps = cm.getNetworkCapabilities(network) ?: return false
      caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrElse {
      // Fallback check when NET_CAPABILITY_VALIDATED is temporarily unavailable on captive/roaming links
      runCatching {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
          ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
      }.getOrDefault(false)
    }
  }

  suspend fun enqueue(
    context: Context,
    idRendicion: String,
    docType: String,
    advanceStage: String,
    sourceRecordId: String,
    requesterUid: String,
    nombreTrabajador: String,
    correoTrabajador: String,
    proyecto: String,
    correoDestino: String,
    ccEmails: String,
    asunto: String,
    resumenJson: String,
    excelSourceFile: File,
    photoSourceFiles: List<File> = emptyList(),
  ): OutboxDispatchItem = withContext(Dispatchers.IO) {
    val appContext = context.applicationContext
    initialize(appContext)
    queueMutex.withLock {
      val root = outboxRootDir(appContext)
      val itemDir = File(root, sanitizeSegment(idRendicion)).apply { mkdirs() }
      val safeExcelName = sanitizeFileName(excelSourceFile.name.ifBlank { "$idRendicion.xlsx" })
      val copiedExcel = File(itemDir, safeExcelName)
      excelSourceFile.copyTo(copiedExcel, overwrite = true)

      val copiedPhotos = photoSourceFiles
        .filter { it.exists() && it.length() > 0L }
        .mapIndexed { idx, src ->
          val safePhotoName = sanitizeFileName(src.name.ifBlank { "Comprobante_${idx + 1}.jpg" })
          val dst = File(itemDir, "${idx + 1}_$safePhotoName")
          src.copyTo(dst, overwrite = true)
          OutboxPhotoEntry(
            fileName = safePhotoName,
            localPath = dst.absolutePath,
            sizeBytes = dst.length(),
          )
        }

      val now = System.currentTimeMillis()
      val newItem = OutboxDispatchItem(
        idRendicion = idRendicion.trim(),
        docType = docType.trim().uppercase(Locale.ROOT),
        advanceStage = advanceStage.trim().lowercase(Locale.ROOT),
        sourceRecordId = sourceRecordId.trim(),
        requesterUid = requesterUid.trim(),
        nombreTrabajador = nombreTrabajador.trim(),
        correoTrabajador = correoTrabajador.trim().lowercase(Locale.ROOT),
        proyecto = proyecto.trim(),
        correoDestino = correoDestino.trim().lowercase(Locale.ROOT),
        ccEmails = ccEmails.trim(),
        asunto = asunto.trim(),
        resumenJson = resumenJson,
        excelFileName = safeExcelName,
        excelPath = copiedExcel.absolutePath,
        excelSizeBytes = copiedExcel.length(),
        fotos = copiedPhotos,
        estado = EmailDispatchStatus.EN_COLA,
        errorMessage = "",
        createdAtMillis = now,
        updatedAtMillis = now,
      )

      val current = loadQueueFromDisk(root)
        .filterNot { it.idRendicion == newItem.idRendicion } + newItem
      saveQueueToDisk(root, current)
      _items.value = current
      newItem
    }
  }

  suspend fun markItemsRetryable(
    context: Context,
    targetUid: String? = null,
  ) = withContext(Dispatchers.IO) {
    val appContext = context.applicationContext
    initialize(appContext)
    queueMutex.withLock {
      val root = outboxRootDir(appContext)
      val current = loadQueueFromDisk(root)
      var changed = false
      val updated = current.map { item ->
        val matchesUid = targetUid.isNullOrBlank() || item.requesterUid == targetUid
        if (matchesUid && item.estado == EmailDispatchStatus.ERROR) {
          changed = true
          item.copy(
            estado = EmailDispatchStatus.EN_COLA,
            errorMessage = "",
            updatedAtMillis = System.currentTimeMillis(),
          )
        } else {
          item
        }
      }
      if (changed) {
        saveQueueToDisk(root, updated)
        _items.value = updated
      }
    }
  }

  suspend fun clearDemoItems(context: Context) = withContext(Dispatchers.IO) {
    val appContext = context.applicationContext
    initialize(appContext)
    queueMutex.withLock {
      val root = outboxRootDir(appContext)
      val current = loadQueueFromDisk(root)
      val (demoItems, realItems) = current.partition {
        it.idRendicion.startsWith("TEST-", ignoreCase = true)
      }
      if (demoItems.isNotEmpty()) {
        demoItems.forEach { item ->
          runCatching { File(root, item.idRendicion).deleteRecursively() }
        }
        saveQueueToDisk(root, realItems)
        _items.value = realItems
      }
    }
  }

  suspend fun procesarColaPendiente(
    context: Context,
    targetUid: String? = null,
    onItemSent: ((OutboxDispatchItem) -> Unit)? = null,
  ): Int = withContext(Dispatchers.IO) {
    val appContext = context.applicationContext
    initialize(appContext)
    if (!isNetworkOnline(appContext)) return@withContext 0

    queueMutex.withLock {
      val root = outboxRootDir(appContext)
      val initialList = loadQueueFromDisk(root)
      val candidates = initialList.filter { item ->
        val matchesUid = targetUid.isNullOrBlank() || item.requesterUid == targetUid
        matchesUid && (item.estado == EmailDispatchStatus.EN_COLA || item.estado == EmailDispatchStatus.ERROR)
      }
      if (candidates.isEmpty()) return@withContext 0

      val baseUrl = resolveConfiguredApiBaseUrl()
      if (baseUrl.isBlank()) {
        val msg = "Falta configurar API_BASE_URL en AI Studio Secrets para el envío automático."
        val errored = loadQueueFromDisk(root).map { item ->
          if (candidates.any { it.idRendicion == item.idRendicion }) {
            item.copy(
              estado = EmailDispatchStatus.ERROR,
              errorMessage = msg,
              updatedAtMillis = System.currentTimeMillis(),
            )
          } else {
            item
          }
        }
        saveQueueToDisk(root, errored)
        _items.value = errored
        return@withContext 0
      }

      val firebaseUser = Firebase.auth.currentUser
      if (firebaseUser == null) return@withContext 0
      val idToken = runCatching { firebaseUser.getIdToken(false).await()?.token.orEmpty() }
        .getOrDefault("")
      if (idToken.isBlank()) return@withContext 0

      var sentCount = 0
      for (candidate in candidates) {
        if (!isNetworkOnline(appContext)) break
        if (firebaseUser.uid != candidate.requesterUid && candidate.requesterUid.isNotBlank()) {
          continue
        }

        updateSingleItem(root, candidate.idRendicion) {
          it.copy(
            estado = EmailDispatchStatus.ENVIANDO,
            errorMessage = "",
            updatedAtMillis = System.currentTimeMillis(),
          )
        }

        val excelFile = File(candidate.excelPath)
        if (!excelFile.exists() || excelFile.length() <= 0L) {
          updateSingleItem(root, candidate.idRendicion) {
            it.copy(
              estado = EmailDispatchStatus.ERROR,
              errorMessage = "No se encontró el archivo Excel local para reintentar.",
              updatedAtMillis = System.currentTimeMillis(),
            )
          }
          continue
        }

        try {
          val payload = buildSendPayloadJson(
            item = candidate,
            excelFile = excelFile,
            uid = firebaseUser.uid,
            idToken = idToken,
          )
          val endpoint = "$baseUrl/api/send-rendicion"
          val req = Request.Builder()
            .url(endpoint)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .addHeader("Authorization", "Bearer $idToken")
            .build()

          val response = httpClient.newCall(req).execute()
          val respCode = response.code
          val respBody = response.body?.string().orEmpty()
          response.close()

          val parsed = parseSendResponse(respCode, respBody)
          val parsedJson = runCatching { JSONObject(respBody) }.getOrNull()
          if (parsed.isSuccess) {
            // ONLY delete heavy outbox files once backend confirms 200 OK
            runCatching { File(root, sanitizeSegment(candidate.idRendicion)).deleteRecursively() }
            removeSingleItem(root, candidate.idRendicion)
            sentCount += 1
            recordTelemetry(
              DispatchServerTelemetry(
                idRendicion = candidate.idRendicion,
                docType = candidate.docType,
                advanceStage = candidate.advanceStage,
                correoDestino = candidate.correoDestino,
                ok = true,
                httpStatus = respCode,
                resendEmailId = parsedJson?.optString("resendEmailId", "").orEmpty(),
                attachmentMode = parsedJson?.optString("attachmentMode", "DIRECT_ATTACHMENTS").orEmpty(),
                totalDecodedBytes = parsedJson?.optLong("totalDecodedBytes", candidate.excelSizeBytes) ?: candidate.excelSizeBytes,
                endpoint = endpoint,
              ),
            )
            onItemSent?.invoke(
              candidate.copy(
                estado = EmailDispatchStatus.ENVIADO,
                updatedAtMillis = System.currentTimeMillis(),
              ),
            )
          } else {
            val errMsg = parsed.exceptionOrNull()?.localizedMessage
              ?: "Error HTTP $respCode al enviar correo."
            recordTelemetry(
              DispatchServerTelemetry(
                idRendicion = candidate.idRendicion,
                docType = candidate.docType,
                advanceStage = candidate.advanceStage,
                correoDestino = candidate.correoDestino,
                ok = false,
                httpStatus = respCode,
                endpoint = endpoint,
                error = errMsg,
              ),
            )
            updateSingleItem(root, candidate.idRendicion) {
              it.copy(
                estado = EmailDispatchStatus.ERROR,
                errorMessage = errMsg,
                updatedAtMillis = System.currentTimeMillis(),
              )
            }
          }
        } catch (ioe: IOException) {
          Log.w(TAG, "Transient network error sending ${candidate.idRendicion}", ioe)
          updateSingleItem(root, candidate.idRendicion) {
            it.copy(
              estado = EmailDispatchStatus.EN_COLA,
              errorMessage = "",
              updatedAtMillis = System.currentTimeMillis(),
            )
          }
          break
        } catch (ex: Exception) {
          Log.w(TAG, "Failed sending ${candidate.idRendicion}", ex)
          updateSingleItem(root, candidate.idRendicion) {
            it.copy(
              estado = EmailDispatchStatus.ERROR,
              errorMessage = ex.localizedMessage ?: "Error al procesar el envío.",
              updatedAtMillis = System.currentTimeMillis(),
            )
          }
        }
      }
      sentCount
    }
  }

  private fun buildSendPayloadJson(
    item: OutboxDispatchItem,
    excelFile: File,
    uid: String,
    idToken: String,
  ): JSONObject {
    val existingPhotos = item.fotos.filter { entry ->
      val f = File(entry.localPath)
      f.exists() && f.length() > 0L
    }
    val totalRawBytes = excelFile.length() + existingPhotos.sumOf { File(it.localPath).length() }
    val useStorage = shouldUseStorageFallback(totalRawBytes)

    val excelObj = if (useStorage) {
      val path = "expenseDispatches/$uid/${sanitizeSegment(item.idRendicion)}/${sanitizeFileName(item.excelFileName)}"
      val dlUrl = uploadFileToFirebaseStorage(excelFile, path, XLSX_MIME, idToken)
      JSONObject().apply {
        put("fileName", item.excelFileName)
        put("storagePath", path)
        put("downloadUrl", dlUrl)
        put("sizeBytes", excelFile.length())
      }
    } else {
      val b64 = Base64.encodeToString(excelFile.readBytes(), Base64.NO_WRAP)
      JSONObject().apply {
        put("fileName", item.excelFileName)
        put("contentBase64", b64)
        put("sizeBytes", excelFile.length())
      }
    }

    val fotosArray = JSONArray()
    existingPhotos.forEach { photo ->
      val pFile = File(photo.localPath)
      if (useStorage) {
        val path = "expenseDispatches/$uid/${sanitizeSegment(item.idRendicion)}/${sanitizeFileName(photo.fileName)}"
        val dlUrl = uploadFileToFirebaseStorage(pFile, path, "image/jpeg", idToken)
        fotosArray.put(
          JSONObject().apply {
            put("fileName", photo.fileName)
            put("storagePath", path)
            put("downloadUrl", dlUrl)
            put("sizeBytes", pFile.length())
          },
        )
      } else {
        val b64 = Base64.encodeToString(pFile.readBytes(), Base64.NO_WRAP)
        fotosArray.put(
          JSONObject().apply {
            put("fileName", photo.fileName)
            put("contentBase64", b64)
            put("sizeBytes", pFile.length())
          },
        )
      }
    }

    val resumenObj = runCatching { JSONObject(item.resumenJson) }.getOrElse { JSONObject() }
    val isDemoDispatch = item.idRendicion.startsWith("TEST-", ignoreCase = true)
    return JSONObject().apply {
      put("idRendicion", item.idRendicion)
      put("docType", item.docType)
      put("advanceStage", item.advanceStage)
      put("sourceRecordId", item.sourceRecordId)
      put("isDemo", isDemoDispatch)
      put("nombreTrabajador", item.nombreTrabajador)
      put("correoTrabajador", item.correoTrabajador)
      put("proyecto", item.proyecto)
      put("correoDestino", item.correoDestino)
      put("ccEmails", item.ccEmails)
      put("asunto", item.asunto)
      put("resumen", resumenObj)
      put("excel", excelObj)
      put("fotos", fotosArray)
    }
  }

  private fun uploadFileToFirebaseStorage(
    file: File,
    storagePath: String,
    mimeType: String,
    idToken: String,
  ): String {
    val encodedPath = URLEncoder.encode(storagePath, "UTF-8")
    val uploadUrl = "https://firebasestorage.googleapis.com/v0/b/$STORAGE_BUCKET/o?uploadType=media&name=$encodedPath"
    val req = Request.Builder()
      .url(uploadUrl)
      .post(file.asRequestBody(mimeType.toMediaType()))
      .addHeader("Authorization", "Firebase $idToken")
      .build()
    val resp = httpClient.newCall(req).execute()
    val body = resp.body?.string().orEmpty()
    val code = resp.code
    resp.close()
    if (code !in 200..299) {
      throw IllegalStateException("No se pudo subir ${file.name} a Storage (HTTP $code)")
    }
    val json = runCatching { JSONObject(body) }.getOrElse { JSONObject() }
    val rawTokens = json.optString("downloadTokens", "")
    val firstToken = rawTokens.split(',').firstOrNull { it.isNotBlank() }?.trim().orEmpty()
    return if (firstToken.isNotBlank()) {
      "https://firebasestorage.googleapis.com/v0/b/$STORAGE_BUCKET/o/$encodedPath?alt=media&token=${URLEncoder.encode(firstToken, "UTF-8")}"
    } else {
      "https://firebasestorage.googleapis.com/v0/b/$STORAGE_BUCKET/o/$encodedPath?alt=media"
    }
  }

  internal fun resolveConfiguredApiBaseUrl(raw: String = BuildConfig.API_BASE_URL): String {
    val cleaned = raw.trim().trimEnd('/')
    if (cleaned.isBlank()) return ""
    if (cleaned.contains("tu-proyecto.vercel.app", ignoreCase = true)) return ""
    if (!cleaned.startsWith("http://") && !cleaned.startsWith("https://")) return ""
    return cleaned
  }

  internal fun parseSendResponse(statusCode: Int, responseBody: String): Result<String> {
    val json = runCatching { JSONObject(responseBody) }.getOrNull()
    val ok = json?.optBoolean("ok", false) == true
    return if (statusCode in 200..299 && ok) {
      Result.success(json.optString("idRendicion", ""))
    } else {
      val serverErr = json?.optString("error", "").orEmpty().ifBlank {
        responseBody.take(180).ifBlank { "Error HTTP $statusCode" }
      }
      Result.failure(IllegalStateException(serverErr))
    }
  }

  private fun updateSingleItem(
    root: File,
    idRendicion: String,
    transform: (OutboxDispatchItem) -> OutboxDispatchItem,
  ) {
    val updated = loadQueueFromDisk(root).map { item ->
      if (item.idRendicion == idRendicion) transform(item) else item
    }
    saveQueueToDisk(root, updated)
    _items.value = updated
  }

  private fun removeSingleItem(root: File, idRendicion: String) {
    val updated = loadQueueFromDisk(root).filterNot { it.idRendicion == idRendicion }
    saveQueueToDisk(root, updated)
    _items.value = updated
  }

  internal fun loadQueueFromDisk(rootDir: File): List<OutboxDispatchItem> = runCatching {
    val file = queueFile(rootDir)
    if (!file.exists() || file.length() <= 0L) return emptyList()
    deserializeQueueFromJson(file.readText(Charsets.UTF_8))
  }.getOrElse { err ->
    Log.w(TAG, "Error loading outbox queue JSON", err)
    emptyList()
  }

  internal fun saveQueueToDisk(rootDir: File, list: List<OutboxDispatchItem>) {
    runCatching {
      rootDir.mkdirs()
      val target = queueFile(rootDir)
      val temp = File(rootDir, "$QUEUE_FILE_NAME.tmp")
      temp.writeText(serializeQueueToJson(list), Charsets.UTF_8)
      if (!temp.renameTo(target)) {
        target.writeText(temp.readText(Charsets.UTF_8), Charsets.UTF_8)
        temp.delete()
      }
    }.onFailure { err ->
      Log.w(TAG, "Error writing outbox queue JSON", err)
    }
  }

  internal fun serializeQueueToJson(list: List<OutboxDispatchItem>): String {
    val arr = JSONArray()
    list.forEach { item ->
      val fotosArr = JSONArray()
      item.fotos.forEach { p ->
        fotosArr.put(
          JSONObject().apply {
            put("fileName", p.fileName)
            put("localPath", p.localPath)
            put("sizeBytes", p.sizeBytes)
          },
        )
      }
      arr.put(
        JSONObject().apply {
          put("idRendicion", item.idRendicion)
          put("docType", item.docType)
          put("advanceStage", item.advanceStage)
          put("sourceRecordId", item.sourceRecordId)
          put("requesterUid", item.requesterUid)
          put("nombreTrabajador", item.nombreTrabajador)
          put("correoTrabajador", item.correoTrabajador)
          put("proyecto", item.proyecto)
          put("correoDestino", item.correoDestino)
          put("ccEmails", item.ccEmails)
          put("asunto", item.asunto)
          put("resumenJson", item.resumenJson)
          put("excelFileName", item.excelFileName)
          put("excelPath", item.excelPath)
          put("excelSizeBytes", item.excelSizeBytes)
          put("fotos", fotosArr)
          put("estado", item.estado.name)
          put("errorMessage", item.errorMessage)
          put("createdAtMillis", item.createdAtMillis)
          put("updatedAtMillis", item.updatedAtMillis)
        },
      )
    }
    return arr.toString()
  }

  internal fun deserializeQueueFromJson(raw: String): List<OutboxDispatchItem> {
    if (raw.isBlank()) return emptyList()
    val arr = JSONArray(raw)
    val result = mutableListOf<OutboxDispatchItem>()
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val id = obj.optString("idRendicion", "").trim()
      if (id.isBlank()) continue
      val fotosArr = obj.optJSONArray("fotos") ?: JSONArray()
      val fotos = mutableListOf<OutboxPhotoEntry>()
      for (j in 0 until fotosArr.length()) {
        val fObj = fotosArr.optJSONObject(j) ?: continue
        val path = fObj.optString("localPath", "")
        if (path.isBlank()) continue
        fotos.add(
          OutboxPhotoEntry(
            fileName = fObj.optString("fileName", "Comprobante.jpg"),
            localPath = path,
            sizeBytes = fObj.optLong("sizeBytes", 0L),
          ),
        )
      }
      result.add(
        OutboxDispatchItem(
          idRendicion = id,
          docType = obj.optString("docType", "RENDICION"),
          advanceStage = obj.optString("advanceStage", ""),
          sourceRecordId = obj.optString("sourceRecordId", ""),
          requesterUid = obj.optString("requesterUid", ""),
          nombreTrabajador = obj.optString("nombreTrabajador", ""),
          correoTrabajador = obj.optString("correoTrabajador", ""),
          proyecto = obj.optString("proyecto", ""),
          correoDestino = obj.optString("correoDestino", ""),
          ccEmails = obj.optString("ccEmails", ""),
          asunto = obj.optString("asunto", ""),
          resumenJson = obj.optString("resumenJson", "{}"),
          excelFileName = obj.optString("excelFileName", "$id.xlsx"),
          excelPath = obj.optString("excelPath", ""),
          excelSizeBytes = obj.optLong("excelSizeBytes", 0L),
          fotos = fotos,
          estado = EmailDispatchStatus.fromRaw(obj.optString("estado", "EN_COLA")),
          errorMessage = obj.optString("errorMessage", ""),
          createdAtMillis = obj.optLong("createdAtMillis", 0L),
          updatedAtMillis = obj.optLong("updatedAtMillis", 0L),
        ),
      )
    }
    return result
  }

  private fun sanitizeSegment(raw: String): String =
    raw.trim().replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "dispatch" }.take(64)

  private fun sanitizeFileName(raw: String): String =
    raw.trim().replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "archivo.bin" }.take(120)
}
