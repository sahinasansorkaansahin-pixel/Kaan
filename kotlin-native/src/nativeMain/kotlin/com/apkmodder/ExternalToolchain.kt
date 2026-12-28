@file:OptIn(ExperimentalForeignApi::class)

package com.apkmodder

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toKString
import platform.posix.fgets
import platform.posix.pclose
import platform.posix.popen

data class CommandResult(
    val exitCode: Int,
    val output: String
)

/**
 * Safely invokes local reverse-engineering and Android build tools
 * (Apktool 2.12.x, baksmali.jar, smali.jar, Ghidra analyzeHeadless, zipalign, apksigner, jarsigner).
 */
object ExternalToolchain {

    private fun shellQuote(arg: String): String {
        return "'" + arg.replace("'", "'\"'\"'") + "'"
    }

    fun run(args: List<String>, redirectStderr: Boolean = true): CommandResult {
        require(args.isNotEmpty()) { "Command arguments must not be empty" }
        val commandLine = args.joinToString(" ") { shellQuote(it) } +
            if (redirectStderr) " 2>&1" else ""

        val pipe = popen(commandLine, "r")
            ?: return CommandResult(-1, "Failed to spawn process: ${args.first()}")

        val output = StringBuilder()
        memScoped {
            val bufferSize = 4096
            val buffer = allocArray<ByteVar>(bufferSize)
            while (fgets(buffer, bufferSize, pipe) != null) {
                output.append(buffer.toKString())
            }
        }
        val exitCode = pclose(pipe)
        return CommandResult(exitCode, output.toString())
    }

    fun isCommandAvailable(command: String): Boolean {
        val result = run(listOf("which", command))
        return result.exitCode == 0 && result.output.trim().isNotEmpty()
    }

    fun detectInstalledTools(): List<ExternalToolStatus> {
        val checks = listOf(
            "Apktool" to listOf("apktool", "--version"),
            "Java" to listOf("java", "-version"),
            "Baksmali" to listOf("baksmali", "--version"),
            "Smali" to listOf("smali", "--version"),
            "Ghidra Headless" to listOf("analyzeHeadless"),
            "zipalign" to listOf("zipalign"),
            "apksigner" to listOf("apksigner", "--version"),
            "jarsigner" to listOf("jarsigner")
        )

        return checks.map { (name, cmd) ->
            val bin = cmd.first()
            val available = isCommandAvailable(bin)
            if (!available) {
                ExternalToolStatus(name, bin, false, "Not found on PATH")
            } else {
                val res = if (cmd.size > 1) run(cmd) else CommandResult(0, "Found on PATH")
                val firstLine = res.output.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: "Installed"
                ExternalToolStatus(name, bin, true, firstLine)
            }
        }
    }

    fun apktoolDecode(apkPath: String, outputDir: String, logger: TerminalLogger): Boolean {
        if (!isCommandAvailable("apktool")) {
            logger.error(LogTool.APKTOOL, "apktool (2.12.x) not found on PATH.")
            return false
        }
        logger.info(LogTool.APKTOOL, "Decoding $apkPath -> $outputDir ...")
        val res = run(listOf("apktool", "d", "-f", apkPath, "-o", outputDir))
        res.output.lineSequence().filter { it.isNotBlank() }.forEach {
            logger.info(LogTool.APKTOOL, it)
        }
        return if (res.exitCode == 0) {
            logger.success(LogTool.APKTOOL, "Decode completed: $outputDir")
            true
        } else {
            logger.error(LogTool.APKTOOL, "apktool decode failed (exit=${res.exitCode})")
            false
        }
    }

    fun apktoolBuild(projectDir: String, outputApk: String, logger: TerminalLogger): Boolean {
        if (!isCommandAvailable("apktool")) {
            logger.error(LogTool.APKTOOL, "apktool (2.12.x) not found on PATH.")
            return false
        }
        logger.info(LogTool.APKTOOL, "Building $projectDir -> $outputApk ...")
        val res = run(listOf("apktool", "b", projectDir, "-o", outputApk))
        res.output.lineSequence().filter { it.isNotBlank() }.forEach {
            logger.info(LogTool.APKTOOL, it)
        }
        return if (res.exitCode == 0) {
            logger.success(LogTool.APKTOOL, "Build completed: $outputApk")
            true
        } else {
            logger.error(LogTool.APKTOOL, "apktool build failed (exit=${res.exitCode})")
            false
        }
    }

    fun runBaksmali(dexPath: String, outputDir: String, jarPath: String?, logger: TerminalLogger): Boolean {
        val args = when {
            !jarPath.isNullOrBlank() -> listOf("java", "-jar", jarPath, "d", dexPath, "-o", outputDir)
            isCommandAvailable("baksmali") -> listOf("baksmali", "d", dexPath, "-o", outputDir)
            else -> {
                logger.error(LogTool.BAKSMALI, "Neither baksmali nor baksmali.jar path provided.")
                return false
            }
        }
        logger.info(LogTool.BAKSMALI, "Disassembling $dexPath -> $outputDir ...")
        val res = run(args)
        return if (res.exitCode == 0) {
            logger.success(LogTool.BAKSMALI, "Baksmali completed: $outputDir")
            true
        } else {
            logger.error(LogTool.BAKSMALI, "Baksmali failed (exit=${res.exitCode}): ${res.output.trim()}")
            false
        }
    }

    fun runSmali(smaliDir: String, outputDex: String, jarPath: String?, logger: TerminalLogger): Boolean {
        val args = when {
            !jarPath.isNullOrBlank() -> listOf("java", "-jar", jarPath, "a", smaliDir, "-o", outputDex)
            isCommandAvailable("smali") -> listOf("smali", "a", smaliDir, "-o", outputDex)
            else -> {
                logger.error(LogTool.SMALI, "Neither smali nor smali.jar path provided.")
                return false
            }
        }
        logger.info(LogTool.SMALI, "Assembling $smaliDir -> $outputDex ...")
        val res = run(args)
        return if (res.exitCode == 0) {
            logger.success(LogTool.SMALI, "Smali completed: $outputDex")
            true
        } else {
            logger.error(LogTool.SMALI, "Smali failed (exit=${res.exitCode}): ${res.output.trim()}")
            false
        }
    }

    fun runGhidraHeadless(
        projectDir: String,
        projectName: String,
        binaryPath: String,
        scriptPath: String?,
        logger: TerminalLogger
    ): Boolean {
        if (!isCommandAvailable("analyzeHeadless")) {
            logger.error(LogTool.GHIDRA, "Ghidra analyzeHeadless not found on PATH.")
            return false
        }
        val args = mutableListOf(
            "analyzeHeadless",
            projectDir,
            projectName,
            "-import", binaryPath
        )
        if (!scriptPath.isNullOrBlank()) {
            args.add("-postScript")
            args.add(scriptPath)
        }
        logger.info(LogTool.GHIDRA, "Starting Ghidra headless analysis for $binaryPath ...")
        val res = run(args)
        return if (res.exitCode == 0) {
            logger.success(LogTool.GHIDRA, "Ghidra analysis finished.")
            true
        } else {
            logger.error(LogTool.GHIDRA, "Ghidra failed (exit=${res.exitCode}): ${res.output.take(500)}")
            false
        }
    }
}
