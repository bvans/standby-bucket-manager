package com.bvans.standbybucket

import java.io.BufferedReader
import java.io.InputStreamReader

object RootShell {
    @Volatile
    private var cachedRoot: Boolean? = null

    fun isShizukuRoot(): Boolean {
        return try {
            ShizukuShell.hasPermission() && ShizukuShell.exec("id -u").output.trim() == "0"
        } catch (_: Throwable) {
            false
        }
    }

    fun hasRoot(forceRecheck: Boolean = false): Boolean {
        if (!forceRecheck) cachedRoot?.let { return it }
        val ok = isShizukuRoot() || runSu("id -u").output.trim() == "0"
        cachedRoot = ok
        return ok
    }

    fun exec(command: String): ShellResult {
        if (isShizukuRoot()) {
            return ShizukuShell.exec(command)
        }
        return runSu(command)
    }

    private fun runSu(command: String): ShellResult {
        return try {
            val proc = ProcessBuilder("su", "-c", command).start()
            val outBuf = StringBuilder()
            val errBuf = StringBuilder()
            val outT = Thread {
                BufferedReader(InputStreamReader(proc.inputStream)).use { r ->
                    r.forEachLine { outBuf.append(it).append('\n') }
                }
            }
            val errT = Thread {
                BufferedReader(InputStreamReader(proc.errorStream)).use { r ->
                    r.forEachLine { errBuf.append(it).append('\n') }
                }
            }
            outT.start()
            errT.start()
            val code = proc.waitFor()
            outT.join()
            errT.join()
            ShellResult(code, outBuf.toString().trim(), errBuf.toString().trim())
        } catch (t: Throwable) {
            ShellResult(-1, "", t.message.orEmpty())
        }
    }
}
