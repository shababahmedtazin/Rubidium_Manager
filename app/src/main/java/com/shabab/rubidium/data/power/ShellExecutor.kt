package com.shabab.rubidium.data.power

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * W11.1 — runs one allow-listed command inside the Shizuku user service.
 *
 * Runs in the privileged process (uid 2000 shell or 0 root). It uses
 * `ProcessBuilder` on the argument array directly — never `sh -c`, never
 * a joined command line — so shell metacharacters in an argument are
 * inert even if one ever slipped past [CommandValidator].
 *
 * This object is deliberately dependency-free (no Android classes, no
 * app code) so it is unit-testable on the JVM: the tests run harmless
 * local commands (`echo`, `sleep`, `head`) against it.
 */
object ShellExecutor {

    /** Hard cap per stream (W11.1 prompt): 1 MB. */
    const val DEFAULT_MAX_OUTPUT_BYTES: Int = 1_048_576

    /** Hard timeout per command (W11.1 prompt): 15 s. */
    const val DEFAULT_TIMEOUT_MS: Long = 15_000L

    private const val TRUNCATED_MARKER = "\n[output truncated at 1 MB]"

    /**
     * Runs [argv] and returns the exit code plus capped stdout/stderr.
     * - Empty argv → [IllegalArgumentException].
     * - The process fails to start → exitCode -1 with the start error.
     * - Timeout → the process is killed and exitCode -1 with a timeout
     *   note in stderr (same -1 convention as [ShellResult.transportFailure]).
     * - A stream longer than [maxOutputBytes] is cut at the cap with
     *   [TRUNCATED_MARKER] appended.
     */
    fun exec(
        argv: List<String>,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        maxOutputBytes: Int = DEFAULT_MAX_OUTPUT_BYTES
    ): ShellResult {
        require(argv.isNotEmpty()) { "argv must not be empty" }
        val process = try {
            ProcessBuilder(argv)
                .redirectErrorStream(false)
                .start()
        } catch (e: Exception) {
            return ShellResult.transportFailure("failed to start ${argv.firstOrNull()}: ${e.message}")
        }
        return try {
            val stdoutCollector = CappedCollector(process.inputStream, maxOutputBytes)
            val stderrCollector = CappedCollector(process.errorStream, maxOutputBytes)
            stdoutCollector.start()
            stderrCollector.start()
            val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                // Give the collectors a moment to drain what was produced.
                stdoutCollector.join(500)
                stderrCollector.join(500)
                return ShellResult(
                    exitCode = -1,
                    stdout = stdoutCollector.text(),
                    stderr = (stderrCollector.text() + "\n[timed out after ${timeoutMs}ms]").trimStart('\n')
                )
            }
            stdoutCollector.join(2_000)
            stderrCollector.join(2_000)
            ShellResult(
                exitCode = process.exitValue(),
                stdout = stdoutCollector.text(),
                stderr = stderrCollector.text()
            )
        } finally {
            runCatching { process.destroy() }
        }
    }

    /** Reads one stream on a daemon thread, stopping at the byte cap. */
    private class CappedCollector(
        private val stream: InputStream,
        private val maxBytes: Int
    ) {
        private val buffer = ByteArrayOutputStream()
        private var truncated = false

        private val worker = thread(start = false, isDaemon = true, name = "shell-collector") {
            val chunk = ByteArray(8192)
            try {
                while (true) {
                    val read = stream.read(chunk)
                    if (read < 0) break
                    val room = maxBytes - buffer.size()
                    if (room <= 0) {
                        truncated = true
                        // Stop consuming: the process may block on a full
                        // pipe, but the caller kills it on timeout; for
                        // a finished process the pipe simply stays full.
                        break
                    }
                    buffer.write(chunk, 0, minOf(read, room))
                    if (read > room) truncated = true
                }
            } catch (_: Exception) {
                // Stream closed by process death — partial output stands.
            } finally {
                runCatching { stream.close() }
            }
        }

        fun start() = worker.start()

        fun join(timeoutMs: Long) = worker.join(timeoutMs)

        fun text(): String {
            val raw = String(buffer.toByteArray(), Charsets.UTF_8)
            return if (truncated) raw + TRUNCATED_MARKER else raw
        }
    }
}
