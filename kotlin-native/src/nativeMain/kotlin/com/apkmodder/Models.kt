package com.apkmodder

import kotlinx.serialization.Serializable

enum class FileType {
    FOLDER,
    SMALI,
    XML,
    PNG,
    DEX,
    BINARY,
    UNKNOWN
}

data class FileNode(
    val id: String,
    val name: String,
    val type: FileType,
    val path: String? = null,
    val children: MutableList<FileNode> = mutableListOf(),
    var isOpen: Boolean = false
)

enum class LogLevel {
    INFO,
    WARN,
    ERROR,
    SUCCESS
}

enum class LogTool(val label: String) {
    SYSTEM("System"),
    APKTOOL("Apktool"),
    BAKSMALI("Baksmali"),
    SMALI("Smali"),
    GHIDRA("Ghidra"),
    SIGNER("Signer"),
    ZIP_ENGINE("ZipEngine"),
    SEYIR_MODU("SeyirModu")
}

data class LogEntry(
    val timestamp: String,
    val level: LogLevel,
    val tool: LogTool,
    val message: String
)

@Serializable
data class AnalysisResult(
    val explanation: String,
    val vulnerability: String? = null,
    val patchSuggestion: String? = null
)

@Serializable
data class AppAnalysis(
    val packageName: String,
    val versionCode: String,
    val versionName: String,
    val permissions: List<String>,
    val activities: List<String>,
    val isBinary: Boolean,
    val totalFiles: Int
)

data class SigningConfig(
    val v1: Boolean = true,
    val v2: Boolean = false,
    val v3: Boolean = false,
    val keystorePath: String? = null,
    val keystorePass: String = "android",
    val keyAlias: String = "my-key-alias",
    val keyPass: String? = null
)

@Serializable
enum class ModOperation {
    REPLACE,
    APPEND,
    DELETE
}

@Serializable
data class ModAction(
    val targetFile: String,
    val operation: ModOperation,
    val searchPattern: String? = null,
    val replacementContent: String? = null,
    val description: String
)

@Serializable
data class ModPlan(
    val actions: List<ModAction>,
    val summary: String
)

data class ExternalToolStatus(
    val name: String,
    val command: String,
    val available: Boolean,
    val versionLine: String
)
