package com.bvans.standbybucket

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader

data class ShellResult(val exitCode: Int, val output: String, val error: String)

object ShizukuShell {
    private val newProcessMethod by lazy {
        Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java
        ).apply { isAccessible = true }
    }

    fun isAvailable(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    fun hasPermission(): Boolean = try {
        isAvailable() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    fun exec(command: String): ShellResult {
        val proc = newProcessMethod.invoke(
            null,
            arrayOf("sh", "-c", command),
            null,
            null
        ) as Process

        val outBuf = StringBuilder()
        val errBuf = StringBuilder()
        val outThread = Thread {
            BufferedReader(InputStreamReader(proc.inputStream)).use { r ->
                r.forEachLine { outBuf.append(it).append('\n') }
            }
        }
        val errThread = Thread {
            BufferedReader(InputStreamReader(proc.errorStream)).use { r ->
                r.forEachLine { errBuf.append(it).append('\n') }
            }
        }
        outThread.start()
        errThread.start()
        val code = proc.waitFor()
        outThread.join()
        errThread.join()
        return ShellResult(code, outBuf.toString().trim(), errBuf.toString().trim())
    }

    fun fetchAllBuckets(): Map<String, Int> {
        // Parse all buckets in a single dumpsys usagestats call (~0.3s vs 20s+ looping `am`)
        val res = exec("dumpsys usagestats")
        val map = HashMap<String, Int>()
        var inUser0States = false
        val pkgRegex = Regex("""package=([^\s]+)""")
        val bucketRegex = Regex("""bucket=(\d+)""")
        res.output.lineSequence().forEach { line ->
            val trimmed = line.trim()
            when {
                trimmed.startsWith("User 0 App Standby States:") -> {
                    inUser0States = true
                    return@forEach
                }
                trimmed.startsWith("User ") && !trimmed.startsWith("User 0 ") -> {
                    inUser0States = false
                    return@forEach
                }
            }
            if (inUser0States && trimmed.startsWith("package=") && trimmed.contains("bucket=")) {
                val pkg = pkgRegex.find(trimmed)?.groupValues?.getOrNull(1)
                val code = bucketRegex.find(trimmed)?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (pkg != null && code != null) map[pkg] = code
            }
        }
        return map
    }

    fun getBucket(pkg: String): Int {
        val res = exec("am get-standby-bucket --user 0 '$pkg'")
        return res.output.trim().toIntOrNull() ?: -1
    }

    fun setBucket(pkg: String, bucket: StandbyBucket): ShellResult =
        exec("am set-standby-bucket --user 0 '$pkg' ${bucket.cliName}")

    fun getRunAnyInBackground(pkg: String): String {
        val res = exec("appops get --user 0 '$pkg' RUN_ANY_IN_BACKGROUND")
        val out = res.output
        return when {
            out.contains("ignore", ignoreCase = true) -> "ignore"
            out.contains("deny", ignoreCase = true) -> "deny"
            out.contains("allow", ignoreCase = true) -> "allow"
            else -> "default"
        }
    }

    fun setRunAnyInBackground(pkg: String, mode: String): ShellResult =
        exec("appops set --user 0 '$pkg' RUN_ANY_IN_BACKGROUND $mode")

    fun enableComponent(pkg: String, component: String): ShellResult {
        val full = if (component.contains("/")) component else "$pkg/$component"
        return exec("pm enable --user 0 '$full'")
    }
}
