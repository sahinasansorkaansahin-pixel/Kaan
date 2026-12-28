package com.apkmodder

/**
 * Generates real SHA-1 V1 JAR manifests (META-INF/MANIFEST.MF and META-INF/CERT.SF)
 * with RFC-compliant 72-byte line folding and CRLF endings.
 * Delegates full PKCS#7 / V1 / V2 / V3 APK cryptographic signing to local apksigner/jarsigner
 * when available via ExternalToolchain.
 */
object SigningEngine {

    private fun foldManifestLine(line: String): String {
        val bytes = line.encodeToByteArray()
        if (bytes.size <= 70) return "$line\r\n"

        val sb = StringBuilder()
        var idx = 0
        var first = true
        while (idx < line.length) {
            val maxChars = if (first) 70 else 69
            val end = (idx + maxChars).coerceAtMost(line.length)
            if (!first) sb.append(' ')
            sb.append(line.substring(idx, end))
            sb.append("\r\n")
            idx = end
            first = false
        }
        return sb.toString()
    }

    fun prepareV1ManifestAndSf(
        archive: ApkArchive,
        config: SigningConfig,
        logger: TerminalLogger
    ) {
        logger.info(LogTool.SIGNER, "Initializing V1 digest engine...")

        val oldMeta = archive.filePaths.filter { it.startsWith("META-INF/", ignoreCase = true) }
        if (oldMeta.isNotEmpty()) {
            oldMeta.forEach { archive.remove(it) }
            logger.info(LogTool.SIGNER, "Cleaned ${oldMeta.size} previous signature files.")
        }

        if (!config.v1) {
            logger.warn(LogTool.SIGNER, "V1 manifest generation disabled in configuration.")
            return
        }

        val entryPaths = archive.filePaths
            .filter { !it.startsWith("META-INF/", ignoreCase = true) }
            .sorted()

        val manifestBuilder = StringBuilder()
        manifestBuilder.append("Manifest-Version: 1.0\r\n")
        manifestBuilder.append("Created-By: APK Modder Pro (Kotlin/Native)\r\n\r\n")

        val sectionDigests = mutableListOf<Pair<String, String>>()
        for ((idx, path) in entryPaths.withIndex()) {
            val bytes = archive.getBytes(path) ?: continue
            val fileSha1 = Sha1.digestBase64(bytes)
            val section = foldManifestLine("Name: $path") +
                foldManifestLine("SHA1-Digest: $fileSha1") +
                "\r\n"
            manifestBuilder.append(section)
            val sectionSha1 = Sha1.digestBase64(section.encodeToByteArray())
            sectionDigests.add(path to sectionSha1)

            if ((idx + 1) % 200 == 0) {
                logger.info(LogTool.SIGNER, "Hashed ${idx + 1}/${entryPaths.size} entries...")
            }
        }

        val manifestText = manifestBuilder.toString()
        val manifestBytes = manifestText.encodeToByteArray()
        archive.putBytes("META-INF/MANIFEST.MF", manifestBytes)
        logger.success(LogTool.SIGNER, "Generated META-INF/MANIFEST.MF (${sectionDigests.size} entries).")

        val manifestDigest = Sha1.digestBase64(manifestBytes)
        val sfBuilder = StringBuilder()
        sfBuilder.append("Signature-Version: 1.0\r\n")
        sfBuilder.append("Created-By: APK Modder Pro (Kotlin/Native)\r\n")
        sfBuilder.append(foldManifestLine("SHA1-Digest-Manifest: $manifestDigest"))
        sfBuilder.append("\r\n")

        for ((path, sectionDigest) in sectionDigests) {
            sfBuilder.append(foldManifestLine("Name: $path"))
            sfBuilder.append(foldManifestLine("SHA1-Digest: $sectionDigest"))
            sfBuilder.append("\r\n")
        }

        archive.putBytes("META-INF/CERT.SF", sfBuilder.toString().encodeToByteArray())
        logger.success(LogTool.SIGNER, "Generated META-INF/CERT.SF with per-entry section SHA-1 digests.")
    }

    /**
     * Produces a real zipaligned and V1/V2/V3 signed APK when zipalign + apksigner (or jarsigner)
     * are installed on the host machine. Never writes fake/raw PKCS#7 signature bytes.
     */
    fun signWithHostToolsIfAvailable(
        unsignedApkPath: String,
        outputApkPath: String,
        config: SigningConfig,
        logger: TerminalLogger
    ): Boolean {
        val keystorePath = config.keystorePath
        if (keystorePath.isNullOrBlank()) {
            logger.warn(
                LogTool.SIGNER,
                "No keystore path provided. Saved repacked archive with verified MANIFEST.MF & CERT.SF. " +
                    "Provide --keystore <path> to produce an installable signed APK via apksigner/jarsigner."
            )
            return false
        }

        val alignedPath = "$outputApkPath.aligned.tmp"
        val hasZipalign = ExternalToolchain.isCommandAvailable("zipalign")
        val sourceForSign = if (hasZipalign) {
            logger.info(LogTool.SIGNER, "Running zipalign (4-byte alignment)...")
            val alignRes = ExternalToolchain.run(
                listOf("zipalign", "-f", "4", unsignedApkPath, alignedPath)
            )
            if (alignRes.exitCode == 0) {
                logger.success(LogTool.SIGNER, "zipalign succeeded.")
                alignedPath
            } else {
                logger.warn(LogTool.SIGNER, "zipalign failed (code ${alignRes.exitCode}): ${alignRes.output.trim()}")
                unsignedApkPath
            }
        } else {
            logger.warn(LogTool.SIGNER, "zipalign not found on PATH; skipping 4-byte alignment.")
            unsignedApkPath
        }

        if (ExternalToolchain.isCommandAvailable("apksigner")) {
            val args = mutableListOf(
                "apksigner", "sign",
                "--ks", keystorePath,
                "--ks-key-alias", config.keyAlias,
                "--ks-pass", "pass:${config.keystorePass}",
                "--v1-signing-enabled", config.v1.toString(),
                "--v2-signing-enabled", config.v2.toString(),
                "--v3-signing-enabled", config.v3.toString(),
                "--out", outputApkPath,
                sourceForSign
            )
            config.keyPass?.let {
                args.add("--key-pass")
                args.add("pass:$it")
            }

            logger.info(LogTool.SIGNER, "Signing with apksigner (V1=${config.v1}, V2=${config.v2}, V3=${config.v3})...")
            val signRes = ExternalToolchain.run(args)
            if (signRes.exitCode == 0) {
                logger.success(LogTool.SIGNER, "Signed APK written to: $outputApkPath")
                return true
            }
            logger.error(LogTool.SIGNER, "apksigner failed (code ${signRes.exitCode}): ${signRes.output.trim()}")
            return false
        }

        if (ExternalToolchain.isCommandAvailable("jarsigner")) {
            val args = listOf(
                "jarsigner",
                "-keystore", keystorePath,
                "-storepass", config.keystorePass,
                "-signedjar", outputApkPath,
                sourceForSign,
                config.keyAlias
            )
            logger.info(LogTool.SIGNER, "apksigner not found; falling back to jarsigner (V1)...")
            val jarRes = ExternalToolchain.run(args)
            if (jarRes.exitCode == 0) {
                logger.success(LogTool.SIGNER, "V1 signed APK written to: $outputApkPath")
                return true
            }
            logger.error(LogTool.SIGNER, "jarsigner failed (code ${jarRes.exitCode}): ${jarRes.output.trim()}")
            return false
        }

        logger.warn(
            LogTool.SIGNER,
            "Neither apksigner nor jarsigner found on PATH. Install Android Build Tools to generate installable PKCS#7/V2/V3 signatures."
        )
        return false
    }
}
