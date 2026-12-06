// W11.1 — privileged shell AIDL. The user service runs in the Shizuku
// process (uid 2000 shell or 0 root) and executes only allow-listed
// argv arrays (see AllowedCommand). No shell is ever involved.
//
// destroy() MUST keep transaction id 16777114: that is the reserved
// destroy method defined by the Shizuku server (transaction 16777115
// on the server side). Shizuku calls it when the service version
// mismatches; our implementation calls System.exit(0) there because
// unbindUserService does NOT kill the user-service process.
package com.shabab.rubidium.data.power;

import com.shabab.rubidium.data.power.ShellResult;

interface IPrivilegedShell {
    ShellResult exec(in String[] argv) = 1;
    void destroy() = 16777114;
}
