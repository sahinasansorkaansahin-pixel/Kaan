@file:OptIn(ExperimentalForeignApi::class)

package com.apkmodder

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import platform.posix.localtime
import platform.posix.time
import platform.posix.time_tVar

class TerminalLogger {
    val entries = mutableListOf<LogEntry>()

    private fun currentTimestamp(): String = memScoped {
        val now = alloc<time_tVar>()
        time(now.ptr)
        val tmPtr = localtime(now.ptr) ?: return "--:--:--"
        val tm = tmPtr.pointed
        val h = tm.tm_hour.toString().padStart(2, '0')
        val m = tm.tm_min.toString().padStart(2, '0')
        val s = tm.tm_sec.toString().padStart(2, '0')
        "$h:$m:$s"
    }

    fun log(tool: LogTool, level: LogLevel, message: String) {
        val ts = currentTimestamp()
        entries.add(LogEntry(ts, level, tool, message))

        val toolColor = when (tool) {
            LogTool.APKTOOL -> "\u001B[34m"
            LogTool.BAKSMALI, LogTool.SMALI -> "\u001B[35m"
            LogTool.GHIDRA -> "\u001B[38;5;208m"
            LogTool.SYSTEM -> "\u001B[37m"
            else -> "\u001B[32m"
        }
        val levelColor = when (level) {
            LogLevel.ERROR -> "\u001B[31m"
            LogLevel.WARN -> "\u001B[33m"
            LogLevel.SUCCESS -> "\u001B[32m"
            LogLevel.INFO -> "\u001B[0m"
        }

        println("\u001B[90m$ts\u001B[0m $toolColor[${tool.label}]\u001B[0m $levelColor$message\u001B[0m")
    }

    fun info(tool: LogTool, message: String) = log(tool, LogLevel.INFO, message)
    fun warn(tool: LogTool, message: String) = log(tool, LogLevel.WARN, message)
    fun error(tool: LogTool, message: String) = log(tool, LogLevel.ERROR, message)
    fun success(tool: LogTool, message: String) = log(tool, LogLevel.SUCCESS, message)
}
