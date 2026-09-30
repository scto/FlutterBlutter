package com.flutterblutter.analysis

import com.flutterblutter.core.files.TaskDirectoryManager
import com.flutterblutter.core.model.AnalysisInput
import com.flutterblutter.core.model.ApkPart
import com.flutterblutter.core.model.FlutterInspection
import com.flutterblutter.core.model.FlutterStatus
import com.flutterblutter.core.model.TaskId
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class PersistedAnalysisRequest(
    val input: AnalysisInput,
    val inspection: FlutterInspection,
)

class TaskRequestStore(private val directories: TaskDirectoryManager) {
    fun save(taskId: TaskId, request: PersistedAnalysisRequest) {
        val target = directories.requestFile(taskId)
        val partial = File(target.parentFile, "${target.name}.part")
        partial.writeText(serialize(request).toString())
        if (target.exists()) target.delete()
        check(partial.renameTo(target)) { "Unable to persist analysis request" }
    }

    fun load(taskId: TaskId): PersistedAnalysisRequest? = runCatching {
        parse(JSONObject(directories.requestFile(taskId).readText()))
    }.getOrNull()

    private fun serialize(request: PersistedAnalysisRequest) = JSONObject().apply {
        put("input", serializeInput(request.input))
        put("inspection", JSONObject().apply {
            put("status", request.inspection.status.name)
            putOpt("abi", request.inspection.abi)
            putOpt("flutterSoSource", request.inspection.flutterSoSource?.let(::serializePart))
            putOpt("appSoSource", request.inspection.appSoSource?.let(::serializePart))
            putOpt("dartVersion", request.inspection.dartVersion)
            putOpt("snapshotHash", request.inspection.snapshotHash)
            put("snapshotFlags", JSONArray(request.inspection.snapshotFlags))
            put("compressedPointers", request.inspection.compressedPointers)
            put("diagnostics", JSONArray(request.inspection.diagnostics))
        })
    }

    private fun serializeInput(input: AnalysisInput) = JSONObject().apply {
        when (input) {
            is AnalysisInput.InstalledApp -> {
                put("type", "installed")
                put("packageName", input.packageName)
            }
            is AnalysisInput.ApkUri -> {
                put("type", "apk")
                put("uri", input.uriString)
            }
            is AnalysisInput.DirectoryApk -> {
                put("type", "directory")
                put("treeUri", input.treeUriString)
                put("documentUri", input.documentUriString)
            }
        }
    }

    private fun serializePart(part: ApkPart) = JSONObject().apply {
        put("apkPath", part.apkPath)
        put("zipEntryPath", part.zipEntryPath)
    }

    private fun parse(root: JSONObject): PersistedAnalysisRequest {
        val inputJson = root.getJSONObject("input")
        val input = when (inputJson.getString("type")) {
            "installed" -> AnalysisInput.InstalledApp(inputJson.getString("packageName"))
            "apk" -> AnalysisInput.ApkUri(inputJson.getString("uri"))
            "directory" -> AnalysisInput.DirectoryApk(
                inputJson.getString("treeUri"),
                inputJson.getString("documentUri"),
            )
            else -> error("Unknown analysis input")
        }
        val json = root.getJSONObject("inspection")
        return PersistedAnalysisRequest(
            input,
            FlutterInspection(
                status = FlutterStatus.valueOf(json.getString("status")),
                abi = json.optNullable("abi"),
                flutterSoSource = json.optJSONObject("flutterSoSource")?.toPart(),
                appSoSource = json.optJSONObject("appSoSource")?.toPart(),
                dartVersion = json.optNullable("dartVersion"),
                diagnostics = json.getJSONArray("diagnostics").toStrings(),
                snapshotHash = json.optNullable("snapshotHash"),
                snapshotFlags = json.getJSONArray("snapshotFlags").toStrings(),
                compressedPointers = json.optBoolean("compressedPointers", true),
            ),
        )
    }
}

private fun JSONObject.optNullable(key: String): String? =
    if (has(key) && !isNull(key)) getString(key) else null

private fun JSONObject.toPart() = ApkPart(getString("apkPath"), getString("zipEntryPath"))

private fun JSONArray.toStrings(): List<String> = (0 until length()).map(::getString)
