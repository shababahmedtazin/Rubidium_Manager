package com.shabab.rubidium.data.power

/**
 * W11.1 — the result of one privileged command run in the Shizuku user
 * service. Also the AIDL parcelable (`ShellResult.aidl`): the field
 * order here MUST match the order [writeToParcel] writes them in.
 */
data class ShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
) : android.os.Parcelable {

    constructor(parcel: android.os.Parcel) : this(
        parcel.readInt(),
        parcel.readString() ?: "",
        parcel.readString() ?: ""
    )

    override fun writeToParcel(parcel: android.os.Parcel, flags: Int) {
        parcel.writeInt(exitCode)
        parcel.writeString(stdout)
        parcel.writeString(stderr)
    }

    override fun describeContents(): Int = 0

    /** True when the command itself ran and reported success. */
    val isSuccess: Boolean get() = exitCode == 0

    /**
     * One-line summary for the audit log: exit code plus the first line
     * of stderr when the command failed (capped so the log stays small).
     */
    fun summary(): String {
        val firstError = stderr.lineSequence().firstOrNull()?.take(200).orEmpty()
        return if (isSuccess) {
            "exit=0"
        } else if (firstError.isBlank()) {
            "exit=$exitCode"
        } else {
            "exit=$exitCode: $firstError"
        }
    }

    companion object {
        /**
         * A failure that never reached the command (binder dead, bind
         * timeout, service missing). exitCode -1 is reserved for this:
         * no real process ever reports -1.
         */
        fun transportFailure(message: String): ShellResult =
            ShellResult(exitCode = -1, stdout = "", stderr = message.take(500))

        /**
         * Must be a @JvmField: the AIDL-generated Stub accesses
         * `ShellResult.CREATOR` from Java. A plain companion-object
         * property would only be reachable as
         * `ShellResult.Companion.getCREATOR()` and the generated code
         * would not compile.
         */
        @JvmField
        val CREATOR: android.os.Parcelable.Creator<ShellResult> =
            object : android.os.Parcelable.Creator<ShellResult> {
                override fun createFromParcel(parcel: android.os.Parcel): ShellResult =
                    ShellResult(parcel)

                override fun newArray(size: Int): Array<ShellResult?> = arrayOfNulls(size)
            }
    }
}
