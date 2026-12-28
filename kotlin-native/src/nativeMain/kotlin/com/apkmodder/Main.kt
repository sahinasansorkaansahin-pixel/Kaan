package com.apkmodder

import kotlinx.coroutines.runBlocking

private fun printBanner() {
    println(
        """
        \u001B[32m╔══════════════════════════════════════════════════════════════╗
        ║            APK MODDER PRO  •  KOTLIN/NATIVE EDITION          ║
        ║   AXML Parser • ZIP Engine • SHA-1 V1 Sign • AI Autopilot   ║
        ╚══════════════════════════════════════════════════════════════╝\u001B[0m
        Type 'help' for available commands.
        """.trimIndent()
    )
}

private fun printHelp() {
    println(
        """
        Commands:
          open <apk-path>                          Load & auto-analyze an .apk archive
          info                                     Show APK Analysis Dashboard (package, perms, activities)
          ls [prefix]                              List Package Explorer file tree
          cat <zip-path>                           Display text/XML/Smali file content
          hex <zip-path> [maxBytes]                Open binary entry in Hex/ASCII viewer
          replace <zip-path> <regex> <replacement> Edit a text/XML/Smali entry inside the APK
          analyze <zip-path>                       Run Gemini AI code analysis on an entry
          cruise <natural-language-command>        Run Seyir Modu AI modification planner
          tools                                    Detect local Apktool, Baksmali, Smali, Ghidra, apksigner
          apktool d <apk> <outDir>                 Decode APK with Apktool 2.12.x
          apktool b <projectDir> <outApk>          Rebuild APK with Apktool 2.12.x
          baksmali <dex> <outDir> [jarPath]        Disassemble DEX to Smali
          smali <smaliDir> <outDex> [jarPath]      Assemble Smali to DEX
          ghidra <projDir> <proj> <bin> [script]   Run Ghidra headless analyzer
          build <output.apk> [--keystore path] [--alias name] [--pass pass] [--v2] [--v3]
                                                   Generate SHA-1 MANIFEST.MF/CERT.SF, repack & sign
          help                                     Show this help menu
          exit | quit                              Exit APK Modder Pro
        """.trimIndent()
    )
}

private fun printAnalysisDashboard(analysis: AppAnalysis) {
    println("\n\u001B[1m=== APK ANALYSIS DASHBOARD ===\u001B[0m")
    println("Package Name : \u001B[36m${analysis.packageName}\u001B[0m")
    println("Version      : ${analysis.versionName} (${analysis.versionCode})")
    println("Manifest     : ${if (analysis.isBinary) "\u001B[33mBinary (AXML)\u001B[0m" else "\u001B[32mText (XML)\u001B[0m"}")
    println("Total Files  : ${analysis.totalFiles}")

    if (analysis.isBinary) {
        println("\u001B[33mNote: Compiled Binary AndroidManifest.xml detected. Run `apktool d` for full XML editing.\u001B[0m")
    }

    println("\n\u001B[32mPermissions (${analysis.permissions.size}):\u001B[0m")
    analysis.permissions.forEach { perm ->
        println("  • ${perm.removePrefix("android.permission.")}")
    }

    println("\n\u001B[38;5;208mActivities (${analysis.activities.size}):\u001B[0m")
    if (analysis.activities.isEmpty()) {
        println("  (None found)")
    } else {
        analysis.activities.forEach { act ->
            println("  • $act")
        }
    }
    println()
}

private fun printFileTree(nodes: List<FileNode>, indent: String = "", prefixFilter: String = "") {
    for (node in nodes) {
        val matchesPrefix = prefixFilter.isEmpty() || (node.path?.startsWith(prefixFilter) == true)
        if (node.type == FileType.FOLDER) {
            val hasMatchingChild = prefixFilter.isEmpty() ||
                node.children.any { it.path?.startsWith(prefixFilter) == true } ||
                matchesPrefix
            if (hasMatchingChild) {
                println("$indent\u001B[33m[${node.name}/]\u001B[0m")
                printFileTree(node.children, "$indent  ", prefixFilter)
            }
        } else if (matchesPrefix) {
            val color = when (node.type) {
                FileType.SMALI -> "\u001B[35m"
                FileType.XML -> "\u001B[34m"
                FileType.DEX -> "\u001B[38;5;208m"
                FileType.PNG -> "\u001B[36m"
                else -> "\u001B[37m"
            }
            println("$indent$color${node.name}\u001B[0m")
        }
    }
}

private fun parseCommandLine(line: String): List<String> {
    val tokens = mutableListOf<String>()
    val current = StringBuilder()
    var inQuotes = false
    var quoteChar = '\u0000'
    var escape = false

    for (ch in line) {
        when {
            escape -> {
                current.append(ch)
                escape = false
            }
            ch == '\\' -> escape = true
            inQuotes && ch == quoteChar -> inQuotes = false
            !inQuotes && (ch == '"' || ch == '\'') -> {
                inQuotes = true
                quoteChar = ch
            }
            !inQuotes && ch.isWhitespace() -> {
                if (current.isNotEmpty()) {
                    tokens.add(current.toString())
                    current.clear()
                }
            }
            else -> current.append(ch)
        }
    }
    if (current.isNotEmpty()) tokens.add(current.toString())
    return tokens
}

fun main(args: Array<String>) {
    val logger = TerminalLogger()
    val geminiClient = GeminiClient()
    val cruiseEngine = CruiseEngine(geminiClient, logger)

    var archive: ApkArchive? = null
    var analysis: AppAnalysis? = null
    var loadedFilePath: String? = null

    fun openApk(path: String) {
        try {
            logger.info(LogTool.ZIP_ENGINE, "Loading APK: $path")
            val loaded = ApkArchive.loadFromFile(path)
            archive = loaded
            loadedFilePath = path
            logger.success(LogTool.ZIP_ENGINE, "Parsed ${loaded.totalEntries} entries.")

            val manifestBytes = loaded.getBytes("AndroidManifest.xml")
            if (manifestBytes != null) {
                logger.info(LogTool.APKTOOL, "Detected AndroidManifest.xml. Parsing Binary/Text...")
                val parsed = ManifestParser.parse(manifestBytes, loaded.totalEntries)
                analysis = parsed
                logger.success(LogTool.APKTOOL, "Package: ${parsed.packageName} (${parsed.permissions.size} permissions)")
                printAnalysisDashboard(parsed)
            } else {
                analysis = null
                logger.warn(LogTool.APKTOOL, "AndroidManifest.xml not found! Verify this is a valid APK.")
            }
        } catch (e: Exception) {
            logger.error(LogTool.SYSTEM, "Failed to open APK: ${e.message}")
        }
    }

    fun handleCommand(tokens: List<String>) {
        if (tokens.isEmpty()) return
        val cmd = tokens[0].lowercase()

        when (cmd) {
            "help" -> printHelp()

            "open" -> {
                val path = tokens.getOrNull(1)
                if (path == null) {
                    logger.error(LogTool.SYSTEM, "Usage: open <apk-path>")
                } else {
                    openApk(path)
                }
            }

            "info" -> {
                val data = analysis
                if (data == null) {
                    logger.warn(LogTool.SYSTEM, "No APK loaded. Run `open <apk-path>` first.")
                } else {
                    printAnalysisDashboard(data)
                }
            }

            "ls" -> {
                val loaded = archive ?: run {
                    logger.warn(LogTool.SYSTEM, "No APK loaded.")
                    return
                }
                val prefix = tokens.getOrNull(1) ?: ""
                printFileTree(loaded.buildFileTree(), prefixFilter = prefix)
            }

            "cat" -> {
                val loaded = archive ?: run {
                    logger.warn(LogTool.SYSTEM, "No APK loaded.")
                    return
                }
                val target = tokens.getOrNull(1) ?: run {
                    logger.error(LogTool.SYSTEM, "Usage: cat <zip-path>")
                    return
                }
                val bytes = loaded.getBytes(target) ?: run {
                    logger.error(LogTool.ZIP_ENGINE, "File not found: $target")
                    return
                }
                if (loaded.isBinaryEntry(target)) {
                    logger.warn(LogTool.SYSTEM, "Binary entry detected; showing Hex view:")
                    println(HexViewer.format(bytes))
                } else {
                    println(bytes.decodeToString())
                }
            }

            "hex" -> {
                val loaded = archive ?: run {
                    logger.warn(LogTool.SYSTEM, "No APK loaded.")
                    return
                }
                val target = tokens.getOrNull(1) ?: run {
                    logger.error(LogTool.SYSTEM, "Usage: hex <zip-path> [maxBytes]")
                    return
                }
                val maxBytes = tokens.getOrNull(2)?.toIntOrNull() ?: 16_384
                val bytes = loaded.getBytes(target) ?: run {
                    logger.error(LogTool.ZIP_ENGINE, "File not found: $target")
                    return
                }
                println(HexViewer.format(bytes, maxBytes))
            }

            "replace" -> {
                val loaded = archive ?: run {
                    logger.warn(LogTool.SYSTEM, "No APK loaded.")
                    return
                }
                if (tokens.size < 4) {
                    logger.error(LogTool.SYSTEM, "Usage: replace <zip-path> <regex> <replacement>")
                    return
                }
                val target = tokens[1]
                val pattern = tokens[2]
                val replacement = tokens[3]
                val bytes = loaded.getBytes(target) ?: run {
                    logger.error(LogTool.ZIP_ENGINE, "File not found: $target")
                    return
                }
                if (ManifestParser.isBinaryAxml(bytes)) {
                    logger.error(LogTool.SYSTEM, "Cannot regex-edit Binary AXML. Decode with `apktool d` first.")
                    return
                }
                val original = bytes.decodeToString()
                val updated = Regex(pattern).replace(original, replacement)
                if (updated == original) {
                    logger.warn(LogTool.SYSTEM, "Pattern did not match in $target")
                } else {
                    loaded.putText(target, updated)
                    logger.success(LogTool.ZIP_ENGINE, "Updated $target in memory.")
                }
            }

            "analyze" -> {
                val loaded = archive ?: run {
                    logger.warn(LogTool.SYSTEM, "No APK loaded.")
                    return
                }
                val target = tokens.getOrNull(1) ?: run {
                    logger.error(LogTool.SYSTEM, "Usage: analyze <zip-path>")
                    return
                }
                val bytes = loaded.getBytes(target) ?: run {
                    logger.error(LogTool.ZIP_ENGINE, "File not found: $target")
                    return
                }
                if (loaded.isBinaryEntry(target)) {
                    logger.warn(LogTool.SYSTEM, "Entry appears binary; decode with baksmali/apktool before AI analysis.")
                    return
                }
                runBlocking {
                    try {
                        logger.info(LogTool.SYSTEM, "Running Gemini AI analysis on $target...")
                        val result = geminiClient.analyzeCode(bytes.decodeToString(), "File: $target")
                        println("\n\u001B[36m=== AI ANALYSIS ===\u001B[0m")
                        println("Explanation : ${result.explanation}")
                        result.vulnerability?.let { println("Findings    : $it") }
                        result.patchSuggestion?.let { println("Notes       : $it") }
                        println()
                    } catch (e: Exception) {
                        logger.error(LogTool.SYSTEM, "AI analysis failed: ${e.message}")
                    }
                }
            }

            "cruise" -> {
                val loaded = archive ?: run {
                    logger.warn(LogTool.SYSTEM, "No APK loaded.")
                    return
                }
                val prompt = tokens.drop(1).joinToString(" ").trim()
                if (prompt.isEmpty()) {
                    logger.error(LogTool.SEYIR_MODU, "Usage: cruise <natural-language-command>")
                    return
                }
                runBlocking {
                    try {
                        cruiseEngine.execute(loaded, prompt)
                    } catch (e: Exception) {
                        logger.error(LogTool.SEYIR_MODU, "Seyir Modu failed: ${e.message}")
                    }
                }
            }

            "tools" -> {
                println("\n\u001B[1m=== HOST TOOLCHAIN STATUS ===\u001B[0m")
                ExternalToolchain.detectInstalledTools().forEach { status ->
                    val badge = if (status.available) "\u001B[32m[OK]\u001B[0m" else "\u001B[31m[--]\u001B[0m"
                    println("  $badge ${status.name.padEnd(18)} ${status.versionLine}")
                }
                println()
            }

            "apktool" -> {
                val sub = tokens.getOrNull(1)?.lowercase()
                when (sub) {
                    "d", "decode" -> {
                        val apk = tokens.getOrNull(2) ?: loadedFilePath
                        val outDir = tokens.getOrNull(3)
                        if (apk == null || outDir == null) {
                            logger.error(LogTool.APKTOOL, "Usage: apktool d <apk-path> <outDir>")
                        } else {
                            ExternalToolchain.apktoolDecode(apk, outDir, logger)
                        }
                    }
                    "b", "build" -> {
                        val projDir = tokens.getOrNull(2)
                        val outApk = tokens.getOrNull(3)
                        if (projDir == null || outApk == null) {
                            logger.error(LogTool.APKTOOL, "Usage: apktool b <projectDir> <output.apk>")
                        } else {
                            ExternalToolchain.apktoolBuild(projDir, outApk, logger)
                        }
                    }
                    else -> logger.error(LogTool.APKTOOL, "Usage: apktool d|b ...")
                }
            }

            "baksmali" -> {
                val dex = tokens.getOrNull(1)
                val outDir = tokens.getOrNull(2)
                val jar = tokens.getOrNull(3)
                if (dex == null || outDir == null) {
                    logger.error(LogTool.BAKSMALI, "Usage: baksmali <dex-path> <outDir> [baksmali.jar]")
                } else {
                    ExternalToolchain.runBaksmali(dex, outDir, jar, logger)
                }
            }

            "smali" -> {
                val smaliDir = tokens.getOrNull(1)
                val outDex = tokens.getOrNull(2)
                val jar = tokens.getOrNull(3)
                if (smaliDir == null || outDex == null) {
                    logger.error(LogTool.SMALI, "Usage: smali <smaliDir> <output.dex> [smali.jar]")
                } else {
                    ExternalToolchain.runSmali(smaliDir, outDex, jar, logger)
                }
            }

            "ghidra" -> {
                if (tokens.size < 4) {
                    logger.error(LogTool.GHIDRA, "Usage: ghidra <projectDir> <projectName> <binaryPath> [postScript]")
                } else {
                    ExternalToolchain.runGhidraHeadless(
                        tokens[1],
                        tokens[2],
                        tokens[3],
                        tokens.getOrNull(4),
                        logger
                    )
                }
            }

            "build" -> {
                val loaded = archive ?: run {
                    logger.warn(LogTool.SYSTEM, "No APK loaded.")
                    return
                }
                val outputPath = tokens.getOrNull(1) ?: run {
                    logger.error(LogTool.SIGNER, "Usage: build <output.apk> [--keystore path] [--alias name] [--pass pass] [--v2] [--v3]")
                    return
                }

                var keystorePath: String? = null
                var keyAlias = "my-key-alias"
                var keystorePass = "android"
                var enableV2 = false
                var enableV3 = false

                var i = 2
                while (i < tokens.size) {
                    when (tokens[i]) {
                        "--keystore" -> keystorePath = tokens.getOrNull(++i)
                        "--alias" -> keyAlias = tokens.getOrNull(++i) ?: keyAlias
                        "--pass" -> keystorePass = tokens.getOrNull(++i) ?: keystorePass
                        "--v2" -> enableV2 = true
                        "--v3" -> enableV3 = true
                    }
                    i++
                }

                val config = SigningConfig(
                    v1 = true,
                    v2 = enableV2,
                    v3 = enableV3,
                    keystorePath = keystorePath,
                    keystorePass = keystorePass,
                    keyAlias = keyAlias
                )

                try {
                    SigningEngine.prepareV1ManifestAndSf(loaded, config, logger)
                    val unsignedPath = if (keystorePath != null) "$outputPath.unsigned.tmp" else outputPath
                    logger.info(LogTool.ZIP_ENGINE, "Repacking archive -> $unsignedPath ...")
                    loaded.saveToFile(unsignedPath)
                    logger.success(LogTool.ZIP_ENGINE, "Repacked archive written to: $unsignedPath")

                    if (keystorePath != null) {
                        SigningEngine.signWithHostToolsIfAvailable(unsignedPath, outputPath, config, logger)
                    }
                } catch (e: Exception) {
                    logger.error(LogTool.SIGNER, "Build failed: ${e.message}")
                }
            }

            else -> logger.warn(LogTool.SYSTEM, "Unknown command: '$cmd'. Type 'help' for usage.")
        }
    }

    printBanner()

    try {
        if (args.isNotEmpty()) {
            handleCommand(args.toList())
            return
        }

        while (true) {
            print("\u001B[32mapkmodder>\u001B[0m ")
            val input = readlnOrNull() ?: break
            val tokens = parseCommandLine(input.trim())
            if (tokens.isEmpty()) continue
            val first = tokens[0].lowercase()
            if (first == "exit" || first == "quit") {
                logger.info(LogTool.SYSTEM, "Goodbye.")
                break
            }
            handleCommand(tokens)
        }
    } finally {
        geminiClient.close()
    }
}
