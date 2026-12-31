# **Setting up OpenJDK CRaC in WSL 2 with IntelliJ IDEA**

Successfully tested with Ubuntu 26.04, OpenJDK 25 CRaC, CRIU 4.3 and IntelliJ IDEA 2026.3 running on Windows.

> **Not sufficient for `kalasim-explore`:** This guide sets up CRaC with the **CRIU** engine. The exploration launcher
> starts its workers with Azul's **Warp** engine, which the Ubuntu packages do not include (`Cannot find CRaC engine warp`).
> To run explorations or `warpTest`, additionally install an Azul Zulu CRaC JDK, for example in `/opt/jdks`. See the
> [user guide](../../docs/userguide/docs/exploration.md#install-and-select-a-warp-capable-jdk). Warp needs no SUID bit.
> The Ubuntu JDK can still be the JDK of the IntelliJ run target, because the launcher discovers the worker JDK separately.

## **1. Install a CRaC-enabled JDK in WSL**

Open an Ubuntu WSL terminal:

```
sudo apt update
sudo apt install openjdk-25-crac-jdk
```

Alternatively, for Java 21:

```
sudo apt install openjdk-21-crac-jdk
```

Configure the Java environment:

```
export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-crac-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

Verify the installation:

```
java -version
java -XX:+PrintFlagsFinal -version | grep CRaC
```

## **2. Configure CRIU permissions**

Ubuntu installs CRIU as a separate package, `crac-criu`. The JDK references it through a symbolic link.

```
ls -l "$JAVA_HOME/lib/criu"
```

The link points to `/usr/sbin/crac-criu`.

Enable the SUID bit on the actual executable:

```
sudo chmod u+s /usr/sbin/crac-criu
```

Verify the permissions:

```
ls -l /usr/sbin/crac-criu
```

Expected permissions:

```
-rwsr-xr-x 1 root root ...
```

This allows the CRIU helper to execute with elevated privileges while the JVM itself runs as a regular user.

**Security note:** SUID is a security-sensitive configuration change. Ensure it is authorized on managed machines. Package updates may reset the permissions.

## **3. Verify WSL kernel compatibility**

```
sudo /usr/sbin/crac-criu check
```

Expected output:

```
Warn: CRIU was built without libnftables support
Looks good.
```

The warning did not prevent successful checkpoint/restore in our experiment.

## **4. Test checkpoint and restore**

Create a minimal Java application on the native WSL filesystem:

```
mkdir -p ~/crac-test
cd ~/crac-test

cat > Test.java <<'EOF'
import jdk.crac.Core;

public class Test {
    public static void main(String[] args) throws Exception {
        System.out.println("Before checkpoint");
        Core.checkpointRestore();
        System.out.println("After restore");
    }
}
EOF

javac Test.java
```

Create a checkpoint:

```
java -XX:CRaCCheckpointTo="$PWD/image" Test
```

Expected output:

```
Before checkpoint
INFO: Starting checkpoint
[0.054s][info][crac] Checkpoint ...
Killed
```

The `Killed` message is expected because CRIU terminates the original JVM after checkpointing.

Restore the checkpoint:

```
java -XX:CRaCRestoreFrom="$PWD/image"
```

Expected output:

```
After restore
```

Both commands work without `sudo`.

## **5. Configure IntelliJ IDEA**

### **Add a WSL run target**

Navigate to:

**Settings → Build, Execution, Deployment → Run Targets**

Add a WSL target with the following configuration:

| Setting                | Value                                     |
| ---------------------- | ----------------------------------------- |
| Target type            | WSL                                       |
| Linux distribution     | Ubuntu-26.04                              |
| JDK home path          | `/usr/lib/jvm/java-25-openjdk-crac-amd64` |
| Classpath folder       | Default                                   |
| Java agents            | Default                                   |
| Project default target | WSL, or select WSL per run configuration  |

### **Disable the debugger instrumentation agent**

Navigate to:

**Settings → Build, Execution, Deployment → Debugger → Async Stack Traces**

Disable **Instrumenting agent**.

This avoids IntelliJ passing a Windows path for `debugger-agent.jar` to the Linux JVM.

### **Run the application**

Select the WSL target in the application run configuration and launch using **Run (**`Shift+F10`**)** rather than Debug.

Debugging caused additional JDWP connectivity errors during our experiments. Active debugger connections can also complicate checkpointing.

### **Handle filesystem paths**

Ensure that checkpoint directories, classpath entries and working directories use Linux-compatible paths.

Prefer native WSL paths such as `/home/brandl/projects/` for checkpoint storage. Avoid passing Windows-style paths directly to the Linux JVM.

## **6. Troubleshooting findings**

The following approaches were investigated but were not needed in the final working configuration.

| Approach                                                | Result                                     |
| ------------------------------------------------------- | ------------------------------------------ |
| `setcap` on the JDK's CRIU symbolic link                | Failed                                     |
| `setcap cap_checkpoint_restore+eip /usr/sbin/crac-criu` | Insufficient                               |
| Running the JVM with `sudo`                             | Worked, but unnecessary                    |
| `-XX:CRaCEngineOptions=args=--unprivileged`             | Rejected by `criuengine`                   |
| Inspecting package ACLs                                 | No special access policy found             |
| Inspecting Ubuntu package installation scripts          | No automatic privilege configuration found |
| Removing experimental capabilities and setting SUID     | **Successful**                             |
| Running through IntelliJ's WSL target                   | **Successful, as reported**                |

The experimental capability was removed before applying the final SUID configuration:

```
sudo setcap -r /usr/sbin/crac-criu
```

This cleanup is only necessary if the capability was previously assigned.

### **WSL or the run target does not start**

| Symptom | Cause and remedy |
| --- | --- |
| IntelliJ: `Deployment shell initialization failed` | Check `wsl -e uname -r` in a Windows terminal first. If it fails too, the problem is WSL and not the run configuration. |
| WSL: `CreateVm/HCS/0x80070569` | The virtual machine lacks the "Log on as a service" right, which a group policy may remove repeatedly. Ask your administrator to grant it to `NT VIRTUAL MACHINE\Virtual Machines`. |
| IntelliJ: `Not a valid absolute path on WslEelDescriptor` | The run configuration contains an invalid `projectPathOnTarget`. Recreate it, or use a configuration without this setting. |

## **7. Minimal setup for future installations**

For an authorized Ubuntu WSL environment, the entire essential terminal setup boils down to:

```
sudo apt update
sudo apt install openjdk-25-crac-jdk

sudo chmod u+s /usr/sbin/crac-criu
sudo /usr/sbin/crac-criu check

export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-crac-amd64
export PATH="$JAVA_HOME/bin:$PATH"

java -version
```

Then configure IntelliJ's WSL run target and select the installed CRaC JDK.

## **Final result**

Native Ubuntu OpenJDK 25 with CRaC

Checkpoint and restore under WSL 2

JVM execution without root privileges

IntelliJ IDEA integration

No custom CRIU wrappers

No additional CRaC engine arguments

No separate Linux VM required, and no Azul JDK for CRaC with CRIU (`kalasim-explore` does need one, see above)

The decisive step was setting the SUID bit on `/usr/sbin/crac-criu`. The remaining work was primarily IntelliJ's WSL integration.

The summary omits redundant diagnostic commands and unsuccessful experiments from the shell history. The standalone checkpoint/restore cycle was conclusively verified; the final IDE execution is based on your reported success.


