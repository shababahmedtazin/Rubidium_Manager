package com.shabab.rubidium.data.power

import android.content.Context
import androidx.annotation.Keep

/**
 * W11.1 — the user service that runs in the Shizuku process (uid 2000
 * shell or 0 root). It implements the AIDL interface
 * [IPrivilegedShell] and does exactly one thing: run the argv it is
 * given through [ShellExecutor].
 *
 * Rules for this class (docs/shizuku-notes.md):
 * - It runs in a different process that is NOT a normal app process:
 *   no Room, no Container, no receivers, no ContentResolver here.
 *   Only [ShellExecutor] (dependency-free) is called.
 * - The default constructor is required by Shizuku; the `Context`
 *   constructor exists since Shizuku API v13 and must be `@Keep`
 *   (Shizuku tries it first).
 * - `destroy()` is the reserved Shizuku destroy method (AIDL
 *   transaction 16777114): `unbindUserService` does NOT kill this
 *   process, so destroy() must call `System.exit(0)` itself.
 */
class ShizukuUserService @Keep constructor() : IPrivilegedShell.Stub() {

    @Keep
    constructor(context: Context) : this()

    override fun exec(argv: Array<String>?): ShellResult {
        val args = argv?.toList()
            ?: return ShellResult.transportFailure("no argv received")
        return ShellExecutor.exec(args)
    }

    override fun destroy() {
        System.exit(0)
    }
}
