package com.apkmodder

/**
 * Seyir Modu (Cruise Mode) autonomous modification planner & safe executor.
 */
class CruiseEngine(
    private val geminiClient: GeminiClient,
    private val logger: TerminalLogger
) {
    suspend fun execute(archive: ApkArchive, prompt: String) {
        logger.info(LogTool.SEYIR_MODU, "USER: \"$prompt\"")
        logger.info(LogTool.SEYIR_MODU, "Analyzing intent and generating plan...")

        val fileNames = archive.filePaths.toList()
        val plan = geminiClient.generateModPlan(prompt, fileNames)
        logger.info(LogTool.SEYIR_MODU, "PLAN: ${plan.summary}")

        for (action in plan.actions) {
            logger.info(LogTool.SEYIR_MODU, "EXEC: ${action.description} on ${action.targetFile}")

            val safeTarget = try {
                ApkArchive.sanitizeZipPath(action.targetFile)
            } catch (e: IllegalArgumentException) {
                logger.error(LogTool.SEYIR_MODU, "Rejected unsafe path: ${action.targetFile}")
                continue
            }

            val resolvedPath = if (archive.contains(safeTarget)) {
                safeTarget
            } else {
                fileNames.firstOrNull { it.contains(safeTarget) }
            }

            if (resolvedPath == null) {
                logger.error(LogTool.SEYIR_MODU, "File not found in APK: ${action.targetFile}")
                continue
            }

            when (action.operation) {
                ModOperation.DELETE -> {
                    archive.remove(resolvedPath)
                    logger.success(LogTool.SEYIR_MODU, "Deleted $resolvedPath")
                }

                ModOperation.APPEND -> {
                    val content = archive.getBytes(resolvedPath) ?: continue
                    if (ManifestParser.isBinaryAxml(content)) {
                        logger.warn(LogTool.SEYIR_MODU, "Skipped binary AXML file $resolvedPath (use apktool decode first).")
                        continue
                    }
                    val updated = content.decodeToString() + "\n" + (action.replacementContent ?: "")
                    archive.putText(resolvedPath, updated)
                    logger.success(LogTool.SEYIR_MODU, "Appended content to $resolvedPath")
                }

                ModOperation.REPLACE -> {
                    val pattern = action.searchPattern
                    val replacement = action.replacementContent
                    if (pattern.isNullOrEmpty() || replacement == null) {
                        logger.warn(LogTool.SEYIR_MODU, "Skipping REPLACE on $resolvedPath: missing pattern or replacement.")
                        continue
                    }

                    val content = archive.getBytes(resolvedPath) ?: continue
                    if (ManifestParser.isBinaryAxml(content)) {
                        logger.warn(LogTool.SEYIR_MODU, "Cannot regex-edit Binary AXML ($resolvedPath). Decode with `apktool d` first.")
                        continue
                    }

                    val originalText = content.decodeToString()
                    val regex = try {
                        Regex(pattern)
                    } catch (e: Exception) {
                        logger.error(LogTool.SEYIR_MODU, "Invalid regex '$pattern': ${e.message}")
                        continue
                    }

                    val updatedText = regex.replace(originalText, replacement)
                    if (updatedText == originalText) {
                        logger.warn(LogTool.SEYIR_MODU, "Pattern '$pattern' not found in $resolvedPath")
                    } else {
                        archive.putText(resolvedPath, updatedText)
                        logger.success(LogTool.SEYIR_MODU, "Modified $resolvedPath")
                    }
                }
            }
        }

        logger.success(LogTool.SEYIR_MODU, "All Seyir Modu actions completed.")
    }
}
